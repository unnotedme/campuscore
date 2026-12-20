package com.campuscore.registrar;

import com.campuscore.common.BusinessRuleException;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * ROL-01 … ROL-03: copies a term's class schedule into another term, so the registrar starts the next
 * term from the last comparable one. Students, grades and coursework are never copied.
 */
@Service
@RestController
@RequestMapping("/api/admin/rollover")
@PreAuthorize("hasRole('ADMIN')")
public class TermRolloverService {
    public record Request(long fromTermId, long toTermId, boolean copyInstructors, boolean copyAppointments,
                          boolean copyGradeCategories, boolean dryRun) {}
    public record Result(int sectionsCopied, int sectionsSkipped, int appointmentsCopied, int categoriesCopied,
                         List<String> sections, boolean dryRun) {}

    private final JdbcClient jdbc;

    public TermRolloverService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping
    @Transactional
    public Result rollover(@RequestBody Request r) {
        if (r.fromTermId() == r.toTermId()) throw new BusinessRuleException("ROL-01", "Choose two different terms");
        record T(long id, java.time.LocalDate startDate) {}
        T from = jdbc.sql("SELECT id, start_date FROM term WHERE id = ?").param(r.fromTermId()).query(T.class).optional()
                .orElseThrow(() -> new BusinessRuleException("ROL-01", "Unknown source term"));
        T to = jdbc.sql("SELECT id, start_date FROM term WHERE id = ?").param(r.toTermId()).query(T.class).optional()
                .orElseThrow(() -> new BusinessRuleException("ROL-01", "Unknown target term"));
        if (!to.startDate().isAfter(from.startDate())) throw new BusinessRuleException("ROL-01", "Roll forward into a later term");

        // ROL-02: skip sections that already exist in the target (same course and section code) and cancelled ones.
        List<String> toCopy = jdbc.sql("""
                SELECT c.code || '-' || s.section_code FROM class_section s JOIN course c ON c.id = s.course_id
                WHERE s.term_id = :from AND s.status <> 'CANCELLED' AND c.active
                  AND NOT EXISTS (SELECT 1 FROM class_section x WHERE x.term_id = :to AND x.course_id = s.course_id AND x.section_code = s.section_code)
                ORDER BY 1""").param("from", from.id()).param("to", to.id()).query(String.class).list();
        int total = jdbc.sql("SELECT count(*) FROM class_section WHERE term_id = ? AND status <> 'CANCELLED'").param(from.id()).query(Integer.class).single();
        if (r.dryRun()) return new Result(toCopy.size(), total - toCopy.size(), 0, 0, toCopy, true);

        int copied = jdbc.sql("""
                INSERT INTO class_section (course_id, term_id, section_code, instructor_id, meeting_days, start_time, end_time, room,
                                           capacity, waitlist_capacity, status)
                SELECT s.course_id, :to, s.section_code, CASE WHEN :instructors THEN s.instructor_id END, s.meeting_days, s.start_time,
                       s.end_time, s.room, s.capacity, s.waitlist_capacity, 'OPEN'
                FROM class_section s JOIN course c ON c.id = s.course_id
                WHERE s.term_id = :from AND s.status <> 'CANCELLED' AND c.active
                  AND NOT EXISTS (SELECT 1 FROM class_section x WHERE x.term_id = :to AND x.course_id = s.course_id AND x.section_code = s.section_code)""")
                .param("from", from.id()).param("to", to.id()).param("instructors", r.copyInstructors()).update();

        int categories = 0;
        if (r.copyGradeCategories()) {
            categories = jdbc.sql("""
                    INSERT INTO grade_category (section_id, name, weight)
                    SELECT n.id, g.name, g.weight FROM grade_category g
                    JOIN class_section o ON o.id = g.section_id AND o.term_id = :from
                    JOIN class_section n ON n.term_id = :to AND n.course_id = o.course_id AND n.section_code = o.section_code
                    ON CONFLICT (section_id, name) DO NOTHING""").param("from", from.id()).param("to", to.id()).update();
        }
        int appointments = 0;
        if (r.copyAppointments()) {
            // ROL-03: same offsets from the start of term
            long days = ChronoUnit.DAYS.between(from.startDate(), to.startDate());
            appointments = jdbc.sql("""
                    INSERT INTO enrollment_appointment (term_id, min_units_earned, opens_at)
                    SELECT :to, min_units_earned, opens_at + make_interval(days => :days) FROM enrollment_appointment WHERE term_id = :from
                    ON CONFLICT (term_id, min_units_earned) DO NOTHING""")
                    .param("from", from.id()).param("to", to.id()).param("days", (int) days).update();
        }
        return new Result(copied, total - copied, appointments, categories, toCopy, false);
    }
}

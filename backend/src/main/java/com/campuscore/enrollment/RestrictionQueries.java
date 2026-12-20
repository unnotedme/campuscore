package com.campuscore.enrollment;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reads holds (ENR-12), appointments (ENR-13) and overrides (OVR-02) for the enrollment rules. */
@Component
public class RestrictionQueries {
    private final JdbcClient jdbc;

    public RestrictionQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> blockingHolds(long studentId) {
        return jdbc.sql("""
                SELECT hold_type || ': ' || reason FROM student_hold
                WHERE student_id = ? AND released_at IS NULL AND blocks_enrollment ORDER BY placed_at""")
                .param(studentId).query(String.class).list();
    }

    /** The appointment with the highest unit threshold the student meets; null if the term defines none. */
    public Instant appointmentOpensAt(long studentId, long termId) {
        return jdbc.sql("""
                SELECT a.opens_at FROM enrollment_appointment a
                JOIN v_student_gpa g ON g.student_id = :student
                WHERE a.term_id = :term AND a.min_units_earned <= g.units_earned
                ORDER BY a.min_units_earned DESC LIMIT 1""")
                .param("student", studentId).param("term", termId)
                .query(Timestamp.class).optional().map(Timestamp::toInstant)
                .orElseGet(() -> termHasAppointments(termId) ? Instant.MAX : null);
    }

    private boolean termHasAppointments(long termId) {
        return jdbc.sql("SELECT count(*) FROM enrollment_appointment WHERE term_id = ?").param(termId)
                .query(Long.class).single() > 0;
    }

    public Set<String> approvedOverrides(long studentId, long sectionId, LocalDate today) {
        return new HashSet<>(jdbc.sql("""
                SELECT override_type FROM enrollment_override
                WHERE student_id = ? AND section_id = ? AND status = 'APPROVED' AND (expires_on IS NULL OR expires_on >= ?)""")
                .params(studentId, sectionId, today).query(String.class).list());
    }

    public void markUsed(long studentId, long sectionId, String type) {
        jdbc.sql("UPDATE enrollment_override SET status = 'USED' WHERE student_id = ? AND section_id = ? AND override_type = ? AND status = 'APPROVED'")
                .params(studentId, sectionId, type).update();
    }

    public Optional<Long> unitsEarned(long studentId) {
        return jdbc.sql("SELECT units_earned FROM v_student_gpa WHERE student_id = ?").param(studentId).query(Long.class).optional();
    }
}

package com.campuscore.restriction;

import com.campuscore.catalog.ClassSection;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.coursework.SectionAccess;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import com.campuscore.student.StudentAccess;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Holds (HLD-*), enrollment overrides (OVR-*) and enrollment appointments (APT-*). */
@Service
public class RestrictionService {
    public record Hold(long id, long studentId, String studentName, String holdType, String reason, boolean blocksEnrollment,
                      String placedBy, Instant placedAt, String releasedBy, Instant releasedAt) {}
    public record NewHold(String holdType, String reason, boolean blocksEnrollment) {}
    public record OverrideRequest(long id, long studentId, String studentName, long sectionId, String section, String overrideType,
                           String reason, String status, Instant requestedAt, String decidedBy, String decisionNote,
                           LocalDate expiresOn) {}
    public record NewOverride(long sectionId, String overrideType, String reason) {}
    public record Appointment(long id, long termId, String termCode, int minUnitsEarned, Instant opensAt) {}
    public record NewAppointment(long termId, int minUnitsEarned, Instant opensAt) {}
    public record MyAppointment(long termId, String termCode, String termName, Instant opensAt, boolean open, Integer unitsEarned) {}

    private static final List<String> HOLD_TYPES = List.of("FINANCIAL", "ADVISING", "DOCUMENTS", "CONDUCT", "REGISTRAR");

    private final JdbcClient jdbc;
    private final CurrentUser currentUser;
    private final StudentAccess students;
    private final SectionAccess sections;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final Clock clock;

    public RestrictionService(JdbcClient jdbc, CurrentUser currentUser, StudentAccess students, SectionAccess sections,
                              NotificationService notifications, SettingsService settings, Clock clock) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.students = students;
        this.sections = sections;
        this.notifications = notifications;
        this.settings = settings;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ holds

    private static final String HOLD_SELECT = """
            SELECT h.id, h.student_id, su.full_name AS student_name, h.hold_type, h.reason, h.blocks_enrollment,
                   pb.full_name AS placed_by, h.placed_at, rb.full_name AS released_by, h.released_at
            FROM student_hold h JOIN student s ON s.id = h.student_id JOIN app_user su ON su.id = s.user_id
            LEFT JOIN app_user pb ON pb.id = h.placed_by LEFT JOIN app_user rb ON rb.id = h.released_by
            """;

    public List<Hold> holds(long studentId, boolean includeReleased) {
        students.requireView(studentId);
        return jdbc.sql(HOLD_SELECT + " WHERE h.student_id = ? AND (? OR h.released_at IS NULL) ORDER BY h.released_at NULLS FIRST, h.placed_at DESC")
                .params(studentId, includeReleased).query(Hold.class).list();
    }

    public List<Hold> activeHolds() {
        if (!currentUser.isAdmin() && !currentUser.isAdvisor()) throw new ForbiddenException("Registrar or advisors only");
        return jdbc.sql(HOLD_SELECT + " WHERE h.released_at IS NULL AND (? OR s.advisor_id = ?) ORDER BY h.placed_at DESC")
                .params(currentUser.isAdmin(), currentUser.id()).query(Hold.class).list();
    }

    /** HLD-02: the registrar places any hold; an advisor places advising holds on their advisees. */
    @Transactional
    public Hold place(long studentId, NewHold r) {
        if (!HOLD_TYPES.contains(r.holdType())) throw new BusinessRuleException("HLD-01", "Unknown hold type " + r.holdType());
        if (r.reason() == null || r.reason().isBlank()) throw new BusinessRuleException("HLD-01", "Give a reason the student will see");
        requireHoldAuthority(studentId, r.holdType());
        long id = jdbc.sql("""
                INSERT INTO student_hold (student_id, hold_type, reason, blocks_enrollment, placed_by)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(studentId, r.holdType(), r.reason().trim(), r.blocksEnrollment(), currentUser.id()).query(Long.class).single();
        notifications.notify(students.userIdOf(studentId), "HOLD", "A hold was placed on your record",
                r.reason() + (r.blocksEnrollment() ? " You cannot enroll until it is released." : ""), "/profile");
        return hold(id);
    }

    @Transactional
    public Hold release(long holdId) {
        Hold h = hold(holdId);
        if (h.releasedAt() != null) throw new BusinessRuleException("HLD-02", "This hold was already released");
        requireHoldAuthority(h.studentId(), h.holdType());
        jdbc.sql("UPDATE student_hold SET released_at = now(), released_by = ? WHERE id = ?").params(currentUser.id(), holdId).update();
        notifications.notify(students.userIdOf(h.studentId()), "HOLD", "A hold was released",
                h.holdType().charAt(0) + h.holdType().substring(1).toLowerCase() + " hold released: " + h.reason(), "/profile");
        return hold(holdId);
    }

    private void requireHoldAuthority(long studentId, String type) {
        if (currentUser.isAdmin()) return;
        if (currentUser.isAdvisor() && "ADVISING".equals(type)) { students.requireAdvise(studentId); return; }
        throw new ForbiddenException("Only the registrar can manage " + type.toLowerCase() + " holds");
    }

    private Hold hold(long id) {
        return jdbc.sql(HOLD_SELECT + " WHERE h.id = ?").param(id).query(Hold.class).optional()
                .orElseThrow(() -> new NotFoundException("Hold", id));
    }

    /**
     * HLD-03: places an automatic financial hold when a student's past-due balance exceeds the threshold,
     * and releases it once the balance is back under. Returns true when something changed.
     */
    @Transactional
    public boolean syncFinancialHold(long studentId) {
        BigDecimal pastDue = jdbc.sql("SELECT past_due FROM v_account_balance WHERE student_id = ?").param(studentId)
                .query(BigDecimal.class).optional().orElse(BigDecimal.ZERO);
        BigDecimal threshold = settings.getDecimal(SettingKey.FINANCIAL_HOLD_THRESHOLD);
        boolean hasHold = jdbc.sql("SELECT EXISTS (SELECT 1 FROM student_hold WHERE student_id = ? AND hold_type = 'FINANCIAL' AND released_at IS NULL)")
                .param(studentId).query(Boolean.class).single();
        long userId = students.userIdOf(studentId);
        if (pastDue.compareTo(threshold) > 0 && !hasHold) {
            jdbc.sql("INSERT INTO student_hold (student_id, hold_type, reason, blocks_enrollment) VALUES (?, 'FINANCIAL', ?, TRUE)")
                    .params(studentId, "Past-due balance of " + pastDue + " on your account").update();
            notifications.notify(userId, "HOLD", "Financial hold placed",
                    "Your past-due balance is " + pastDue + ". Enrollment is blocked until it is below " + threshold + ".", "/account");
            return true;
        }
        if (pastDue.compareTo(threshold) <= 0 && hasHold) {
            jdbc.sql("UPDATE student_hold SET released_at = now() WHERE student_id = ? AND hold_type = 'FINANCIAL' AND released_at IS NULL")
                    .param(studentId).update();
            notifications.notify(userId, "HOLD", "Financial hold released", "Your account is in good standing.", "/account");
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ overrides

    private static final String OVR_SELECT = """
            SELECT o.id, o.student_id, su.full_name AS student_name, o.section_id,
                   c.code || '-' || cs.section_code || ' ' || t.code AS section, o.override_type, o.reason, o.status,
                   o.requested_at, du.full_name AS decided_by, o.decision_note, o.expires_on
            FROM enrollment_override o JOIN student s ON s.id = o.student_id JOIN app_user su ON su.id = s.user_id
            JOIN class_section cs ON cs.id = o.section_id JOIN course c ON c.id = cs.course_id JOIN term t ON t.id = cs.term_id
            LEFT JOIN app_user du ON du.id = o.decided_by
            """;

    public List<OverrideRequest> myOverrides() {
        return jdbc.sql(OVR_SELECT + " WHERE o.student_id = ? ORDER BY o.requested_at DESC").param(students.me()).query(OverrideRequest.class).list();
    }

    /** Requests for the instructor's sections (all of them for the registrar). */
    public List<OverrideRequest> overridesToDecide(boolean pendingOnly) {
        if (!currentUser.isAdmin() && !currentUser.isProfessor()) throw new ForbiddenException("Instructors and the registrar only");
        return jdbc.sql(OVR_SELECT + " WHERE (? OR cs.instructor_id = ?) AND (NOT ? OR o.status = 'PENDING') ORDER BY o.status = 'PENDING' DESC, o.requested_at DESC")
                .params(currentUser.isAdmin(), currentUser.id(), pendingOnly).query(OverrideRequest.class).list();
    }

    /** OVR-01/03: a student asks for permission to take a full class or to waive a prerequisite. */
    @Transactional
    public OverrideRequest request(NewOverride r) {
        long studentId = students.me();
        if (!List.of("CAPACITY", "PREREQUISITE").contains(r.overrideType())) {
            throw new BusinessRuleException("OVR-01", "Choose a capacity or prerequisite override");
        }
        if (r.reason() == null || r.reason().trim().length() < 10) {
            throw new BusinessRuleException("OVR-01", "Explain why in at least 10 characters");
        }
        ClassSection s = sections.section(r.sectionId());
        if (s.getTerm().getEnrollmentClose().isBefore(LocalDate.now(clock))) {
            throw new BusinessRuleException("OVR-02", "Enrollment for " + s.getTerm().getName() + " has closed");
        }
        boolean live = jdbc.sql("SELECT EXISTS (SELECT 1 FROM enrollment_override WHERE student_id = ? AND section_id = ? AND override_type = ? AND status IN ('PENDING','APPROVED'))")
                .params(studentId, r.sectionId(), r.overrideType()).query(Boolean.class).single();
        if (live) throw new BusinessRuleException("OVR-03", "You already have a request for this class");
        long id = jdbc.sql("INSERT INTO enrollment_override (student_id, section_id, override_type, reason) VALUES (?, ?, ?, ?) RETURNING id")
                .params(studentId, r.sectionId(), r.overrideType(), r.reason().trim()).query(Long.class).single();
        if (s.getInstructor() != null) {
            notifications.notify(s.getInstructor().getId(), "OVERRIDE", "Permission request for " + s.label(),
                    ("CAPACITY".equals(r.overrideType()) ? "Seat in a full class" : "Prerequisite waiver") + ": " + r.reason(), "/requests");
        }
        return override(id);
    }

    /** OVR-04: the instructor (or registrar) approves with an expiry, or denies. */
    @Transactional
    public OverrideRequest decide(long id, boolean approve, String note) {
        OverrideRequest o = override(id);
        sections.requireStaff(o.sectionId());
        if (!"PENDING".equals(o.status())) throw new BusinessRuleException("OVR-04", "This request was already decided");
        LocalDate expires = approve ? LocalDate.now(clock).plusDays(settings.getInt(SettingKey.OVERRIDE_VALID_DAYS)) : null;
        jdbc.sql("UPDATE enrollment_override SET status = ?, decided_by = ?, decided_at = now(), decision_note = ?, expires_on = ? WHERE id = ?")
                .params(approve ? "APPROVED" : "DENIED", currentUser.id(), note, expires, id).update();
        notifications.notify(students.userIdOf(o.studentId()), "OVERRIDE",
                (approve ? "Permission granted for " : "Permission denied for ") + o.section(),
                approve ? "Enroll before " + expires + " to use it." + (note == null ? "" : " " + note) : (note == null ? "" : note),
                "/enrollment");
        return override(id);
    }

    @Transactional
    public OverrideRequest cancel(long id) {
        OverrideRequest o = override(id);
        if (o.studentId() != students.me()) throw new ForbiddenException("You can only cancel your own requests");
        jdbc.sql("UPDATE enrollment_override SET status = 'CANCELLED' WHERE id = ? AND status IN ('PENDING','APPROVED')").param(id).update();
        return override(id);
    }

    private OverrideRequest override(long id) {
        return jdbc.sql(OVR_SELECT + " WHERE o.id = ?").param(id).query(OverrideRequest.class).optional()
                .orElseThrow(() -> new NotFoundException("OverrideRequest request", id));
    }

    // ------------------------------------------------------------------ appointments

    public List<Appointment> appointments(Long termId) {
        return jdbc.sql("""
                SELECT a.id, a.term_id, t.code AS term_code, a.min_units_earned, a.opens_at FROM enrollment_appointment a
                JOIN term t ON t.id = a.term_id WHERE CAST(? AS BIGINT) IS NULL OR a.term_id = ?
                ORDER BY t.start_date, a.opens_at""").params(termId, termId).query(Appointment.class).list();
    }

    /** APT-02: students with more units earned get an earlier (or equal) time. */
    @Transactional
    public Appointment saveAppointment(NewAppointment r) {
        if (r.minUnitsEarned() < 0) throw new BusinessRuleException("APT-01", "Units must be zero or more");
        List<Appointment> others = appointments(r.termId()).stream().filter(a -> a.minUnitsEarned() != r.minUnitsEarned()).toList();
        for (Appointment a : others) {
            boolean wrongOrder = a.minUnitsEarned() > r.minUnitsEarned() ? a.opensAt().isAfter(r.opensAt()) : a.opensAt().isBefore(r.opensAt());
            if (wrongOrder) {
                throw new BusinessRuleException("APT-02", "Students with more units must not register later (conflicts with the "
                        + a.minUnitsEarned() + "+ units group)");
            }
        }
        long id = jdbc.sql("""
                INSERT INTO enrollment_appointment (term_id, min_units_earned, opens_at) VALUES (?, ?, ?)
                ON CONFLICT (term_id, min_units_earned) DO UPDATE SET opens_at = EXCLUDED.opens_at RETURNING id""")
                .params(r.termId(), r.minUnitsEarned(), java.sql.Timestamp.from(r.opensAt())).query(Long.class).single();
        return appointments(r.termId()).stream().filter(a -> a.id() == id).findFirst().orElseThrow();
    }

    public void deleteAppointment(long id) {
        jdbc.sql("DELETE FROM enrollment_appointment WHERE id = ?").param(id).update();
    }

    /** APT-03: when the calling student may start enrolling in each open or upcoming term. */
    public List<MyAppointment> myAppointments() {
        long studentId = students.me();
        Instant now = clock.instant();
        return jdbc.sql("""
                SELECT t.id AS term_id, t.code AS term_code, t.name AS term_name,
                       (SELECT a.opens_at FROM enrollment_appointment a WHERE a.term_id = t.id AND a.min_units_earned <= g.units_earned
                        ORDER BY a.min_units_earned DESC LIMIT 1) AS opens_at, g.units_earned
                FROM term t CROSS JOIN v_student_gpa g
                WHERE g.student_id = ? AND t.enrollment_close >= ? AND EXISTS (SELECT 1 FROM enrollment_appointment a WHERE a.term_id = t.id)
                ORDER BY t.start_date""").params(studentId, LocalDate.now(clock))
                .query((rs, i) -> {
                    var ts = rs.getTimestamp("opens_at");
                    Instant opens = ts == null ? null : ts.toInstant();
                    return new MyAppointment(rs.getLong("term_id"), rs.getString("term_code"), rs.getString("term_name"),
                            opens, opens != null && !opens.isAfter(now), rs.getInt("units_earned"));
                }).list();
    }
}

package com.campuscore.advising;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.notification.NotificationService;
import com.campuscore.student.StudentAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** ADV-01 … ADV-03: advisors, their advisees, and advising notes. */
@RestController
@RequestMapping("/api/advising")
public class AdvisingController {
    public record Advisee(long studentId, String studentNumber, String fullName, String email, String programCode,
                          String status, BigDecimal gpa, Integer unitsEarned, long activeHolds, String planStatus,
                          String advisorName) {}
    public record Note(long id, String body, boolean visibleToStudent, String author, Instant createdAt) {}
    public record NewNote(@NotBlank @Size(max = 4000) String body, boolean visibleToStudent) {}
    public record Advisor(long id, String fullName, String department, long advisees) {}
    public record AssignAdvisor(Long advisorId) {}

    private final JdbcClient jdbc;
    private final CurrentUser currentUser;
    private final StudentAccess access;
    private final NotificationService notifications;

    public AdvisingController(JdbcClient jdbc, CurrentUser currentUser, StudentAccess access, NotificationService notifications) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.access = access;
        this.notifications = notifications;
    }

    /** ADV-01: an advisor's caseload (the registrar sees every advised student). */
    @GetMapping("/advisees")
    @PreAuthorize("hasAnyRole('ADVISOR','ADMIN')")
    public List<Advisee> advisees() {
        return jdbc.sql("""
                SELECT s.id AS student_id, s.student_number, u.full_name, u.email, p.code AS program_code, s.status,
                       g.gpa, g.units_earned,
                       (SELECT count(*) FROM student_hold h WHERE h.student_id = s.id AND h.released_at IS NULL) AS active_holds,
                       ap.status AS plan_status, adv.full_name AS advisor_name
                FROM student s
                JOIN app_user u ON u.id = s.user_id
                LEFT JOIN app_user adv ON adv.id = s.advisor_id
                LEFT JOIN academic_program p ON p.id = s.program_id
                LEFT JOIN v_student_gpa g ON g.student_id = s.id
                LEFT JOIN academic_plan ap ON ap.student_id = s.id
                WHERE (:admin AND s.advisor_id IS NOT NULL) OR s.advisor_id = :me
                ORDER BY (ap.status = 'SUBMITTED') DESC NULLS LAST, s.status = 'PROBATION' DESC, u.full_name""")
                .param("admin", currentUser.isAdmin()).param("me", currentUser.id()).query(Advisee.class).list();
    }

    @GetMapping("/advisors")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Advisor> advisors() {
        return jdbc.sql("""
                SELECT u.id, u.full_name, u.department, count(s.id) AS advisees
                FROM app_user u LEFT JOIN student s ON s.advisor_id = u.id
                WHERE u.role = 'ADVISOR' GROUP BY u.id ORDER BY u.full_name""").query(Advisor.class).list();
    }

    /** ADV-03: the registrar assigns (or removes) a student's advisor. */
    @PutMapping("/students/{studentId}/advisor")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void assign(@PathVariable long studentId, @RequestBody AssignAdvisor r) {
        if (r.advisorId() != null) {
            boolean isAdvisor = jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE id = ? AND role = 'ADVISOR')")
                    .param(r.advisorId()).query(Boolean.class).single();
            if (!isAdvisor) throw new BusinessRuleException("ADV-03", "The selected user is not an advisor");
        }
        jdbc.sql("UPDATE student SET advisor_id = ? WHERE id = ?").params(r.advisorId(), studentId).update();
        if (r.advisorId() != null) {
            notifications.notify(access.userIdOf(studentId), "ADVISING", "You have a new advisor",
                    "An academic advisor has been assigned to you.", "/plan");
        }
    }

    /** ADV-02: students see only notes their advisor shared with them. */
    @GetMapping("/students/{studentId}/notes")
    public List<Note> notes(@PathVariable long studentId) {
        access.requireView(studentId);
        boolean all = currentUser.isAdmin() || currentUser.isAdvisor();
        if (currentUser.isProfessor()) return List.of();
        return jdbc.sql("""
                SELECT n.id, n.body, n.visible_to_student, u.full_name AS author, n.created_at
                FROM advising_note n JOIN app_user u ON u.id = n.author_id
                WHERE n.student_id = :sid AND (:all OR n.visible_to_student)
                ORDER BY n.created_at DESC""").param("sid", studentId).param("all", all).query(Note.class).list();
    }

    @GetMapping("/me/notes")
    public List<Note> myNotes() {
        return notes(access.me());
    }

    @PostMapping("/students/{studentId}/notes")
    @Transactional
    public Note addNote(@PathVariable long studentId, @Valid @RequestBody NewNote r) {
        access.requireAdvise(studentId);
        long id = jdbc.sql("INSERT INTO advising_note (student_id, author_id, body, visible_to_student) VALUES (?, ?, ?, ?) RETURNING id")
                .params(studentId, currentUser.id(), r.body().trim(), r.visibleToStudent()).query(Long.class).single();
        if (r.visibleToStudent()) {
            notifications.notify(access.userIdOf(studentId), "ADVISING", "New note from your advisor",
                    r.body().length() > 120 ? r.body().substring(0, 117) + "…" : r.body(), "/plan");
        }
        return jdbc.sql("""
                SELECT n.id, n.body, n.visible_to_student, u.full_name AS author, n.created_at
                FROM advising_note n JOIN app_user u ON u.id = n.author_id WHERE n.id = ?""").param(id).query(Note.class).single();
    }

    @DeleteMapping("/notes/{noteId}")
    @Transactional
    public void deleteNote(@PathVariable long noteId) {
        int n = jdbc.sql("DELETE FROM advising_note WHERE id = ? AND (author_id = ? OR ?)")
                .params(noteId, currentUser.id(), currentUser.isAdmin()).update();
        if (n == 0) throw new com.campuscore.common.ForbiddenException("Only the author can delete a note");
    }
}

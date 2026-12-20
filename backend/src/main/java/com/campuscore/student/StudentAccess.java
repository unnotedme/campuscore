package com.campuscore.student;

import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Who may see or act on a student's record (NFR-01):
 * the student, their assigned advisor, an instructor who teaches them, and the registrar.
 */
@Component
public class StudentAccess {
    private final JdbcClient jdbc;
    private final CurrentUser currentUser;

    public StudentAccess(JdbcClient jdbc, CurrentUser currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    /** The calling student's id. */
    public long me() {
        if (!currentUser.isStudent()) throw new ForbiddenException("Only students have a student record");
        return jdbc.sql("SELECT id FROM student WHERE user_id = ?").param(currentUser.id())
                .query(Long.class).optional().orElseThrow(() -> new NotFoundException("Student for user", currentUser.id()));
    }

    /** Read access: self, advisor, instructor, admin. */
    public void requireView(long studentId) {
        if (currentUser.isAdmin()) return;
        long me = currentUser.id();
        boolean ok = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM student s WHERE s.id = :sid AND (s.user_id = :me OR s.advisor_id = :me))
                    OR EXISTS (SELECT 1 FROM enrollment e JOIN class_section c ON c.id = e.section_id
                               WHERE e.student_id = :sid AND c.instructor_id = :me)""")
                .param("sid", studentId).param("me", me).query(Boolean.class).single();
        if (!ok) throw new ForbiddenException("You do not have access to this student's record");
    }

    /** Advising actions: the assigned advisor or the registrar. */
    public void requireAdvise(long studentId) {
        if (currentUser.isAdmin()) return;
        boolean ok = currentUser.isAdvisor() && jdbc.sql("SELECT EXISTS (SELECT 1 FROM student WHERE id = ? AND advisor_id = ?)")
                .params(studentId, currentUser.id()).query(Boolean.class).single();
        if (!ok) throw new ForbiddenException("Only the student's advisor or the registrar can do this");
    }

    public long userIdOf(long studentId) {
        return jdbc.sql("SELECT user_id FROM student WHERE id = ?").param(studentId).query(Long.class)
                .optional().orElseThrow(() -> new NotFoundException("Student", studentId));
    }
}

package com.campuscore.coursework;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL used by the reminder job: enrolled students with no submission for work due in a window. */
@Repository
public class ReminderQueries {
    private final JdbcClient jdbc;

    public ReminderQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record DueItem(long assignmentId, String title, Instant dueAt, long sectionId, String sectionLabel,
                          long studentId, long userId) {}

    public List<DueItem> unsubmittedDueBetween(Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT a.id, a.title, a.due_at, cs.id, c.code || '-' || cs.section_code, s.id, s.user_id
                        FROM assignment a
                        JOIN class_section cs ON cs.id = a.section_id
                        JOIN course c         ON c.id = cs.course_id
                        JOIN enrollment e     ON e.section_id = cs.id AND e.status = 'ENROLLED'
                        JOIN student s        ON s.id = e.student_id
                        WHERE a.due_at BETWEEN :from AND :to
                          AND NOT EXISTS (SELECT 1 FROM submission sub
                                          WHERE sub.assignment_id = a.id AND sub.student_id = s.id)
                        ORDER BY a.due_at""")
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((rs, n) -> new DueItem(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
                        rs.getLong(4), rs.getString(5), rs.getLong(6), rs.getLong(7)))
                .list();
    }
}

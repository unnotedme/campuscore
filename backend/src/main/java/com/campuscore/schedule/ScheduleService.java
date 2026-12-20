package com.campuscore.schedule;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.schedule.ScheduleBuilder.Slot;
import java.sql.Time;
import java.time.LocalTime;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Loads sections for the schedule builder (SCH-01); shared by the builder page and the AI assistant. */
@Service
public class ScheduleService {
    private final JdbcClient jdbc;

    public ScheduleService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public ScheduleBuilder.Result build(long studentId, long termId, List<Long> courseIds, int limit, boolean avoidWaitlist,
                                        boolean keepCurrent) {
        if (courseIds == null || courseIds.isEmpty()) throw new BusinessRuleException("SCH-01", "Pick at least one course");
        if (courseIds.size() > 8) throw new BusinessRuleException("SCH-01", "Pick at most 8 courses");
        Map<Long, List<Slot>> byCourse = new LinkedHashMap<>();
        courseIds.forEach(id -> byCourse.put(id, new ArrayList<>()));
        jdbc.sql("""
                SELECT cs.id, c.id AS course_id, c.code, cs.section_code, cs.meeting_days, cs.start_time, cs.end_time,
                       u.full_name, cs.room, v.capacity - v.enrolled_count AS seats_left,
                       v.waitlist_capacity - v.waitlisted_count AS waitlist_left
                FROM class_section cs JOIN course c ON c.id = cs.course_id JOIN v_section_enrollment v ON v.section_id = cs.id
                LEFT JOIN app_user u ON u.id = cs.instructor_id
                WHERE cs.term_id = :term AND cs.status = 'OPEN' AND c.id IN (:courses)
                ORDER BY c.code, cs.section_code""")
                .param("term", termId).param("courses", courseIds)
                .query((rs, i) -> {
                    int seats = rs.getInt("seats_left");
                    if (seats <= 0 && rs.getInt("waitlist_left") <= 0) return null;   // completely full
                    return new Slot(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            time(rs.getTime(6)), time(rs.getTime(7)), rs.getString(8), rs.getString(9), Math.max(seats, 0), seats <= 0);
                }).list().stream().filter(Objects::nonNull).forEach(s -> byCourse.get(s.courseId()).add(s));
        // SCH-02: name the courses that have no open section with room, instead of returning nothing silently
        List<Long> empty = byCourse.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(Map.Entry::getKey).toList();
        if (!empty.isEmpty()) {
            List<String> codes = jdbc.sql("SELECT code FROM course WHERE id IN (:ids) ORDER BY code").param("ids", empty).query(String.class).list();
            return new ScheduleBuilder.Result(List.of(), 0, codes.isEmpty() ? List.of("unknown course") : codes);
        }

        List<Slot> fixed = !keepCurrent ? List.of() : jdbc.sql("""
                SELECT cs.id, c.id, c.code, cs.section_code, cs.meeting_days, cs.start_time, cs.end_time, u.full_name, cs.room
                FROM enrollment e JOIN class_section cs ON cs.id = e.section_id JOIN course c ON c.id = cs.course_id
                LEFT JOIN app_user u ON u.id = cs.instructor_id
                WHERE e.student_id = ? AND cs.term_id = ? AND e.status IN ('ENROLLED','WAITLISTED')""")
                .params(studentId, termId)
                .query((rs, i) -> new Slot(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        time(rs.getTime(6)), time(rs.getTime(7)), rs.getString(8), rs.getString(9), 0, false)).list()
                .stream().filter(s -> !courseIds.contains(s.courseId())).toList();
        return ScheduleBuilder.build(byCourse, fixed, Math.max(1, Math.min(limit, 50)), avoidWaitlist);
    }

    private static LocalTime time(Time t) {
        return t == null ? null : t.toLocalTime();
    }
}

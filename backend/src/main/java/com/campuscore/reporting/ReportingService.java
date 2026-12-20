package com.campuscore.reporting;

import com.campuscore.common.NotFoundException;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administrative reports (RPT-01 … RPT-05). Plain SQL over the reporting views. */
@Service
public class ReportingService {
    public record ReportInfo(String id, String title, String description, boolean needsTerm) {}

    public record Report(ReportInfo info, List<String> columns, List<Map<String, Object>> rows) {}

    private record Definition(ReportInfo info, String sql) {}

    private final JdbcClient jdbc;
    private final SettingsService settings;
    private final Map<String, Definition> definitions = new LinkedHashMap<>();

    public ReportingService(JdbcClient jdbc, SettingsService settings) {
        this.jdbc = jdbc;
        this.settings = settings;

        define("section-enrollment", "Section enrollment", "Seats, waitlists and fill rate per section (RPT-01)", true, """
                SELECT course_code || '-' || section_code AS section, course_title, instructor_name AS instructor,
                       capacity, enrolled_count AS enrolled, waitlisted_count AS waitlisted, fill_pct, status
                FROM v_section_enrollment
                WHERE term_id = :termId
                ORDER BY fill_pct DESC, section""");

        define("status-counts", "Students by status", "Head count per student status (RPT-02)", false, """
                SELECT status, COUNT(*) AS students,
                       ROUND(100.0 * COUNT(*) / SUM(COUNT(*)) OVER (), 1) AS pct
                FROM student
                GROUP BY status
                ORDER BY students DESC""");

        define("program-enrollment", "Students by program", "Head count and average GPA per program (RPT-02)", false, """
                SELECT p.code, p.name, p.degree_level,
                       COUNT(s.id) FILTER (WHERE s.status IN ('ACTIVE', 'PROBATION')) AS active_students,
                       COUNT(s.id) AS all_students,
                       ROUND(AVG(g.gpa), 2) AS avg_gpa
                FROM academic_program p
                LEFT JOIN student s ON s.program_id = p.id
                LEFT JOIN v_student_gpa g ON g.student_id = s.id
                GROUP BY p.id
                ORDER BY active_students DESC, p.code""");

        define("gpa-distribution", "GPA distribution", "Students per cumulative GPA band (RPT-03)", false, """
                WITH banded AS (
                    SELECT CASE WHEN gpa IS NULL THEN 'No GPA yet'
                                WHEN gpa >= 3.5 THEN '3.50 – 4.00'
                                WHEN gpa >= 3.0 THEN '3.00 – 3.49'
                                WHEN gpa >= 2.5 THEN '2.50 – 2.99'
                                WHEN gpa >= 2.0 THEN '2.00 – 2.49'
                                ELSE 'Below 2.00' END AS band,
                           CASE WHEN gpa IS NULL THEN 6 WHEN gpa >= 3.5 THEN 1 WHEN gpa >= 3.0 THEN 2
                                WHEN gpa >= 2.5 THEN 3 WHEN gpa >= 2.0 THEN 4 ELSE 5 END AS ord
                    FROM v_student_gpa)
                SELECT band, COUNT(*) AS students FROM banded GROUP BY band, ord ORDER BY ord""");

        define("at-risk", "Students at academic risk",
                "On probation, below the GPA threshold, with overdue work, or attending less than the configured share of classes (RPT-03, ATT-02)", false, """
                WITH overdue AS (
                    SELECT e.student_id, COUNT(*) AS items
                    FROM enrollment e JOIN assignment a ON a.section_id = e.section_id
                    WHERE e.status = 'ENROLLED' AND a.due_at < now()
                      AND NOT EXISTS (SELECT 1 FROM submission sub WHERE sub.assignment_id = a.id AND sub.student_id = e.student_id)
                    GROUP BY e.student_id),
                attendance AS (
                    SELECT v.student_id, MIN(v.rate) AS lowest_rate
                    FROM v_attendance_rate v JOIN class_section cs ON cs.id = v.section_id JOIN term t ON t.id = cs.term_id
                    WHERE current_date BETWEEN t.start_date AND t.end_date
                    GROUP BY v.student_id)
                SELECT st.student_number, u.full_name AS student, p.code AS program, st.status, g.gpa,
                       COALESCE(o.items, 0) AS overdue_items, att.lowest_rate AS lowest_attendance_pct
                FROM student st
                JOIN app_user u ON u.id = st.user_id
                LEFT JOIN academic_program p ON p.id = st.program_id
                LEFT JOIN v_student_gpa g ON g.student_id = st.id
                LEFT JOIN overdue o ON o.student_id = st.id
                LEFT JOIN attendance att ON att.student_id = st.id
                WHERE st.status IN ('ACTIVE', 'PROBATION')
                  AND (st.status = 'PROBATION' OR g.gpa < :threshold OR o.items > 0 OR att.lowest_rate < :attendance)
                ORDER BY g.gpa NULLS LAST, student""");

        define("waitlists", "Waitlist demand", "Sections with students waiting for a seat (RPT-04)", false, """
                SELECT term_code AS term, course_code || '-' || section_code AS section, course_title,
                       capacity, enrolled_count AS enrolled, waitlisted_count AS waitlisted,
                       waitlist_capacity - waitlisted_count AS waitlist_spots_left
                FROM v_section_enrollment
                WHERE waitlisted_count > 0
                ORDER BY waitlisted_count DESC, section""");
        defineExtended();
    }

    private void defineExtended() {
        define("enrollment-trend", "Enrollment by term", "Enrolled seats, distinct students and units per term (RPT-05)", false, """
                SELECT t.code AS term, COUNT(e.id) AS seats, COUNT(DISTINCT e.student_id) AS students, COALESCE(SUM(c.units), 0) AS units
                FROM term t
                LEFT JOIN class_section cs ON cs.term_id = t.id
                LEFT JOIN enrollment e ON e.section_id = cs.id AND e.status IN ('ENROLLED', 'COMPLETED')
                LEFT JOIN course c ON c.id = cs.course_id
                GROUP BY t.id ORDER BY t.start_date""");

        define("grade-distribution", "Grade distribution", "Final grades awarded per letter (RPT-05)", false, """
                SELECT g.letter AS grade, COUNT(e.id) AS students,
                       ROUND(100.0 * COUNT(e.id) / NULLIF(SUM(COUNT(e.id)) OVER (), 0), 1) AS pct
                FROM grade_scale g LEFT JOIN enrollment e ON e.grade = g.letter AND e.status IN ('COMPLETED', 'DROPPED')
                GROUP BY g.letter, g.sort_order ORDER BY g.sort_order""");

        define("course-evaluations", "Course evaluations", "Average ratings per class, only with 3 or more responses (EVL-03)", false, """
                SELECT t.code AS term, c.code || '-' || cs.section_code AS section, u.full_name AS instructor, COUNT(r.id) AS responses,
                       ROUND(AVG(r.rating_course), 2) AS course, ROUND(AVG(r.rating_instructor), 2) AS instructor_rating,
                       ROUND(AVG(r.rating_workload), 2) AS workload
                FROM evaluation_response r JOIN class_section cs ON cs.id = r.section_id JOIN course c ON c.id = cs.course_id
                JOIN term t ON t.id = cs.term_id LEFT JOIN app_user u ON u.id = cs.instructor_id
                GROUP BY t.code, t.start_date, c.code, cs.section_code, u.full_name
                HAVING COUNT(r.id) >= 3
                ORDER BY t.start_date DESC, section""");

        define("holds", "Active holds", "Holds on student records by type (HLD-01)", false, """
                SELECT h.hold_type, u.full_name AS student, s.student_number, h.reason, h.blocks_enrollment, h.placed_at::date AS placed_on
                FROM student_hold h JOIN student s ON s.id = h.student_id JOIN app_user u ON u.id = s.user_id
                WHERE h.released_at IS NULL ORDER BY h.hold_type, h.placed_at""");

        define("account-balances", "Account balances", "Outstanding and past-due balances (FIN-04)", false, """
                SELECT s.student_number, u.full_name AS student, b.balance, b.past_due
                FROM v_account_balance b JOIN student s ON s.id = b.student_id JOIN app_user u ON u.id = s.user_id
                WHERE b.balance <> 0 ORDER BY b.past_due DESC, b.balance DESC""");
    }

    private void define(String id, String title, String description, boolean needsTerm, String sql) {
        definitions.put(id, new Definition(new ReportInfo(id, title, description, needsTerm), sql));
    }

    public List<ReportInfo> catalogue() {
        return definitions.values().stream().map(Definition::info).toList();
    }

    @Transactional(readOnly = true)
    public Report run(String id, Long termId) {
        Definition d = definitions.get(id);
        if (d == null) throw new NotFoundException("Report", id);
        if (d.info().needsTerm() && termId == null) throw new IllegalArgumentException("termId is required");
        var spec = jdbc.sql(d.sql());
        if (d.sql().contains(":termId")) spec = spec.param("termId", termId);
        if (d.sql().contains(":threshold")) spec = spec.param("threshold", settings.getDecimal(SettingKey.PROBATION_GPA_THRESHOLD));
        if (d.sql().contains(":attendance")) spec = spec.param("attendance", settings.getInt(SettingKey.ATTENDANCE_RISK_PERCENT));
        List<Map<String, Object>> rows = spec.query().listOfRows();
        List<String> columns = rows.isEmpty() ? List.of() : new ArrayList<>(rows.get(0).keySet());
        return new Report(d.info(), columns, rows);
    }

    /** RPT-05 */
    public String toCsv(Report report) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join(",", report.columns().stream().map(ReportingService::csv).toList())).append("\r\n");
        for (Map<String, Object> row : report.rows()) {
            sb.append(String.join(",", report.columns().stream().map(c -> csv(row.get(c))).toList())).append("\r\n");
        }
        return sb.toString();
    }

    static String csv(Object value) {
        if (value == null) return "";
        String s = value.toString();
        // Neutralise spreadsheet formula injection, then quote if needed.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !(value instanceof Number)) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}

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
                "On probation, below the GPA threshold, or with overdue unsubmitted work (RPT-03)", false, """
                SELECT st.student_number, u.full_name AS student, p.code AS program, st.status, g.gpa,
                       (SELECT COUNT(*)
                        FROM enrollment e
                        JOIN assignment a ON a.section_id = e.section_id
                        WHERE e.student_id = st.id AND e.status = 'ENROLLED' AND a.due_at < now()
                          AND NOT EXISTS (SELECT 1 FROM submission sub
                                          WHERE sub.assignment_id = a.id AND sub.student_id = st.id)) AS overdue_items
                FROM student st
                JOIN app_user u ON u.id = st.user_id
                LEFT JOIN academic_program p ON p.id = st.program_id
                LEFT JOIN v_student_gpa g ON g.student_id = st.id
                WHERE st.status IN ('ACTIVE', 'PROBATION')
                  AND (st.status = 'PROBATION' OR g.gpa < :threshold
                       OR EXISTS (SELECT 1 FROM enrollment e JOIN assignment a ON a.section_id = e.section_id
                                  WHERE e.student_id = st.id AND e.status = 'ENROLLED' AND a.due_at < now()
                                    AND NOT EXISTS (SELECT 1 FROM submission sub
                                                    WHERE sub.assignment_id = a.id AND sub.student_id = st.id)))
                ORDER BY g.gpa NULLS LAST, student""");

        define("waitlists", "Waitlist demand", "Sections with students waiting for a seat (RPT-04)", false, """
                SELECT term_code AS term, course_code || '-' || section_code AS section, course_title,
                       capacity, enrolled_count AS enrolled, waitlisted_count AS waitlisted,
                       waitlist_capacity - waitlisted_count AS waitlist_spots_left
                FROM v_section_enrollment
                WHERE waitlisted_count > 0
                ORDER BY waitlisted_count DESC, section""");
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

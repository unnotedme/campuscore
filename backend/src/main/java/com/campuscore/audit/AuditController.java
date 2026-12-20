package com.campuscore.audit;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** AUD-LOG-03: the registrar can see who changed what, filtered by table, row or student. */
@RestController
@RequestMapping("/api/admin/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    public record AuditEntry(long id, String tableName, String rowId, String action, String changes,
                             Long studentId, String studentName, String changedBy, Instant changedAt) {}

    private final JdbcClient jdbc;

    public AuditController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<AuditEntry> search(@RequestParam(required = false) String table, @RequestParam(required = false) Long studentId,
                                   @RequestParam(required = false) String rowId, @RequestParam(defaultValue = "100") int limit) {
        return jdbc.sql("""
                SELECT a.id, a.table_name, a.row_id, a.action, a.changes::text AS changes, a.student_id,
                       su.full_name AS student_name, COALESCE(u.full_name, 'System') AS changed_by, a.changed_at
                FROM audit_log a
                LEFT JOIN app_user u ON u.id = a.changed_by
                LEFT JOIN student s ON s.id = a.student_id
                LEFT JOIN app_user su ON su.id = s.user_id
                WHERE (CAST(:table AS TEXT) IS NULL OR a.table_name = :table)
                  AND (CAST(:student AS BIGINT) IS NULL OR a.student_id = :student)
                  AND (CAST(:row AS TEXT) IS NULL OR a.row_id = :row)
                ORDER BY a.changed_at DESC, a.id DESC
                LIMIT :limit""")
                .param("table", table).param("student", studentId).param("row", rowId).param("limit", Math.min(limit, 500))
                .query(AuditEntry.class).list();
    }

    @GetMapping("/tables")
    public List<String> tables() {
        return jdbc.sql("SELECT DISTINCT table_name FROM audit_log ORDER BY 1").query(String.class).list();
    }
}

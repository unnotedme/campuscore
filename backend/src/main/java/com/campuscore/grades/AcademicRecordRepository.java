package com.campuscore.grades;

import java.math.BigDecimal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** GRD-03 cumulative figures, read from the v_student_gpa view. */
@Repository
public class AcademicRecordRepository {
    private final JdbcClient jdbc;

    public AcademicRecordRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record GpaSummary(int unitsAttempted, int unitsEarned, BigDecimal gpa) {}

    public GpaSummary summary(long studentId) {
        return jdbc.sql("""
                        SELECT units_attempted, units_earned, gpa
                        FROM v_student_gpa WHERE student_id = :id""")
                .param("id", studentId)
                .query((rs, n) -> new GpaSummary(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3)))
                .optional()
                .orElse(new GpaSummary(0, 0, null));
    }
}

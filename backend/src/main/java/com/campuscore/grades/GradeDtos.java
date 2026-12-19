package com.campuscore.grades;

import com.campuscore.enrollment.EnrollmentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

public final class GradeDtos {
    private GradeDtos() {}

    public record GradeEntry(@NotNull Long enrollmentId, @NotBlank String grade) {}

    public record PostGradesRequest(@NotEmpty List<@Valid GradeEntry> grades) {}

    public record CourseLine(Long enrollmentId, String courseCode, String courseTitle, int units,
                             EnrollmentStatus status, String grade, BigDecimal points) {}

    public record TermRecord(String termCode, String termName, List<CourseLine> courses,
                             int unitsAttempted, int unitsEarned, BigDecimal termGpa) {}

    public record Transcript(Long studentId, String studentNumber, String studentName, String program,
                             String status, List<TermRecord> terms,
                             int unitsAttempted, int unitsEarned, BigDecimal cumulativeGpa) {}
}

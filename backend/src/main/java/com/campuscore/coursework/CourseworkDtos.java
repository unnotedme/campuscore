package com.campuscore.coursework;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;

public final class CourseworkDtos {
    private CourseworkDtos() {}

    public record MaterialDto(Long id, Long sectionId, String title, String description, String fileName,
                              String contentType, Long sizeBytes, Instant uploadedAt) {}

    public record AssignmentRequest(@NotBlank @Size(max = 150) String title, String description,
                                    @NotNull Assignment.Type type, @NotNull Instant dueAt,
                                    @NotNull @Positive BigDecimal maxPoints) {}

    /** For students {@code mySubmission} is filled in; for instructors the counts are. */
    public record AssignmentDto(Long id, Long sectionId, String sectionLabel, String courseTitle, String title,
                                String description, Assignment.Type type, Instant dueAt, BigDecimal maxPoints,
                                SubmissionDto mySubmission, Long submissionCount, Long ungradedCount) {}

    public record SubmissionDto(Long id, Long assignmentId, Long studentId, String studentName, String studentNumber,
                                String content, String fileName, Instant submittedAt, boolean late,
                                BigDecimal score, String feedback, Instant gradedAt) {
        static SubmissionDto of(Submission s) {
            return new SubmissionDto(s.getId(), s.getAssignment().getId(), s.getStudent().getId(),
                    s.getStudent().getUser().getFullName(), s.getStudent().getStudentNumber(), s.getContent(),
                    s.getFileName(), s.getSubmittedAt(), s.isLate(), s.getScore(), s.getFeedback(), s.getGradedAt());
        }
    }

    public record ScoreRequest(@NotNull @PositiveOrZero BigDecimal score, @Size(max = 4000) String feedback) {}
}

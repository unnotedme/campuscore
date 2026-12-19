package com.campuscore.enrollment;

import com.campuscore.common.RuleViolation;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

public final class EnrollmentDtos {
    private EnrollmentDtos() {}

    public record EnrollRequest(@NotNull Long sectionId, Long studentId) {}

    public enum Outcome { ENROLL, WAITLIST, REJECT }

    /** Result of a "validate my cart" preview. */
    public record ValidationResult(Long sectionId, String sectionLabel, Outcome outcome,
                                   List<RuleViolation> violations, long seatsAvailable, long waitlistLength) {}

    public record EnrollmentDto(Long id, Long studentId, String studentName, String studentNumber,
                                Long sectionId, String sectionLabel, String courseTitle, int units,
                                Long termId, String termCode, String termName,
                                EnrollmentStatus status, Integer waitlistPosition, String grade,
                                String meetingDays, LocalTime startTime, LocalTime endTime, String room,
                                String instructorName, Instant enrolledAt) {

        public static EnrollmentDto of(Enrollment e) {
            var s = e.getSection();
            var st = e.getStudent();
            return new EnrollmentDto(e.getId(), st.getId(), st.getUser().getFullName(), st.getStudentNumber(),
                    s.getId(), s.label(), s.getCourse().getTitle(), s.getCourse().getUnits(),
                    s.getTerm().getId(), s.getTerm().getCode(), s.getTerm().getName(),
                    e.getStatus(), e.getWaitlistPosition(), e.getGrade(),
                    s.getMeetingDays(), s.getStartTime(), s.getEndTime(), s.getRoom(),
                    s.getInstructor() == null ? null : s.getInstructor().getFullName(), e.getEnrolledAt());
        }
    }
}

package com.campuscore.enrollment;

import com.campuscore.catalog.ClassSection;
import com.campuscore.grades.GradeScale;
import com.campuscore.student.Student;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the enrollment rules need, gathered up front so the rules themselves are a
 * pure function that can be unit-tested without a database.
 *
 * @param termSeats          the student's ENROLLED/WAITLISTED rows in the section's term
 * @param history            the student's graded enrollments (any term)
 * @param maxUnits           unit cap that applies to this student (ENR-08)
 * @param blockingHolds      active holds that block enrollment, as "TYPE: reason" (ENR-12)
 * @param appointmentOpensAt when this student's enrollment appointment opens, or null if the term has none (ENR-13)
 * @param approvedOverrides  approved, unexpired override types for this section: CAPACITY, PREREQUISITE (OVR-02)
 */
public record EnrollmentContext(
        Student student,
        ClassSection section,
        List<Enrollment> termSeats,
        List<Enrollment> history,
        Map<String, GradeScale> gradeScale,
        int maxUnits,
        LocalDate today,
        Instant now,
        List<String> blockingHolds,
        Instant appointmentOpensAt,
        Set<String> approvedOverrides) {

    /** Context with no holds, appointments or overrides. */
    public EnrollmentContext(Student student, ClassSection section, List<Enrollment> termSeats, List<Enrollment> history,
                             Map<String, GradeScale> gradeScale, int maxUnits, LocalDate today) {
        this(student, section, termSeats, history, gradeScale, maxUnits, today,
                today.atTime(12, 0).toInstant(ZoneOffset.UTC), List.of(), null, Set.of());
    }

    public EnrollmentContext withRestrictions(List<String> holds, Instant appointment, Set<String> overrides) {
        return new EnrollmentContext(student, section, termSeats, history, gradeScale, maxUnits, today, now,
                holds, appointment, overrides);
    }

    public boolean hasOverride(String type) {
        return approvedOverrides.contains(type);
    }
}

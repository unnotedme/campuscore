package com.campuscore.enrollment;

import com.campuscore.catalog.ClassSection;
import com.campuscore.grades.GradeScale;
import com.campuscore.student.Student;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Everything the enrollment rules need, gathered up front so the rules themselves are a
 * pure function that can be unit-tested without a database.
 *
 * @param termSeats   the student's ENROLLED/WAITLISTED rows in the section's term
 * @param history     the student's graded enrollments (any term)
 * @param maxUnits    unit cap that applies to this student (ENR-08)
 */
public record EnrollmentContext(
        Student student,
        ClassSection section,
        List<Enrollment> termSeats,
        List<Enrollment> history,
        Map<String, GradeScale> gradeScale,
        int maxUnits,
        LocalDate today) {}

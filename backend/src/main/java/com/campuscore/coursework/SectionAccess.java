package com.campuscore.coursework;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Who may see and change what inside a class section. */
@Component
public class SectionAccess {
    private final ClassSectionRepository sections;
    private final EnrollmentRepository enrollments;
    private final StudentRepository students;
    private final CurrentUser currentUser;

    public SectionAccess(ClassSectionRepository sections, EnrollmentRepository enrollments,
                         StudentRepository students, CurrentUser currentUser) {
        this.sections = sections;
        this.enrollments = enrollments;
        this.students = students;
        this.currentUser = currentUser;
    }

    public ClassSection section(long sectionId) {
        return sections.findById(sectionId).orElseThrow(() -> new NotFoundException("Section", sectionId));
    }

    /** Instructor of the section, or an admin. */
    public ClassSection requireStaff(long sectionId) {
        ClassSection s = section(sectionId);
        if (!currentUser.isAdmin() && !s.isTaughtBy(currentUser.id())) {
            throw new ForbiddenException("Only the instructor of " + s.label() + " can do this");
        }
        return s;
    }

    /** Staff, or a student currently enrolled (or who completed it). */
    public ClassSection requireMember(long sectionId) {
        ClassSection s = section(sectionId);
        if (currentUser.isAdmin() || s.isTaughtBy(currentUser.id())) return s;
        if (currentStudentSeat(sectionId).isEmpty()) {
            throw new ForbiddenException("You are not enrolled in " + s.label());
        }
        return s;
    }

    /** The calling student's enrolled/completed seat in the section, if any. */
    public Optional<Enrollment> currentStudentSeat(long sectionId) {
        if (!currentUser.isStudent()) return Optional.empty();
        return currentStudent().flatMap(st -> enrollments.findAllForStudent(st.getId()).stream()
                .filter(e -> e.getSection().getId() == sectionId)
                .filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED || e.getStatus() == EnrollmentStatus.COMPLETED)
                .findFirst());
    }

    public Optional<Student> currentStudent() {
        return currentUser.isStudent() ? students.findByUserId(currentUser.id()) : Optional.empty();
    }
}

package com.campuscore.enrollment;

import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.enrollment.EnrollmentDtos.*;
import com.campuscore.student.StudentService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/enrollments")
public class EnrollmentController {
    private final EnrollmentService enrollment;
    private final StudentService students;
    private final CurrentUser currentUser;

    public EnrollmentController(EnrollmentService enrollment, StudentService students, CurrentUser currentUser) {
        this.enrollment = enrollment;
        this.students = students;
        this.currentUser = currentUser;
    }

    /** The caller's own seats (students), or a given student's (admins). */
    @GetMapping
    public List<EnrollmentDto> list(@RequestParam(required = false) Long studentId) {
        return enrollment.forStudent(resolveStudent(studentId));
    }

    @PostMapping("/validate")
    public ValidationResult validate(@Valid @RequestBody EnrollRequest request) {
        return enrollment.validate(resolveStudent(request.studentId()), request.sectionId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EnrollmentDto enroll(@Valid @RequestBody EnrollRequest request) {
        return enrollment.enroll(resolveStudent(request.studentId()), request.sectionId());
    }

    @DeleteMapping("/{id}")
    public EnrollmentDto drop(@PathVariable long id) {
        return enrollment.drop(id, currentUser.id(), currentUser.isAdmin());
    }

    @GetMapping("/sections/{sectionId}/roster")
    public List<EnrollmentDto> roster(@PathVariable long sectionId) {
        return enrollment.roster(sectionId, currentUser.id(), currentUser.isAdmin());
    }

    private long resolveStudent(Long requested) {
        if (currentUser.isAdmin()) {
            if (requested == null) throw new IllegalArgumentException("studentId is required");
            return requested;
        }
        if (!currentUser.isStudent()) throw new ForbiddenException("Only students and admins manage enrollments");
        long own = students.studentIdForUser(currentUser.id());
        if (requested != null && requested != own) throw new ForbiddenException("You can only manage your own enrollment");
        return own;
    }
}

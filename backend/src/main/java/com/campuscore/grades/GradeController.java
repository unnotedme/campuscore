package com.campuscore.grades;

import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.grades.GradeDtos.*;
import com.campuscore.student.StudentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/grades")
public class GradeController {
    private final GradeService grades;
    private final StudentService students;
    private final CurrentUser currentUser;

    private final com.campuscore.student.StudentAccess studentAccess;

    public GradeController(GradeService grades, StudentService students, CurrentUser currentUser,
                           com.campuscore.student.StudentAccess studentAccess) {
        this.studentAccess = studentAccess;
        this.grades = grades;
        this.students = students;
        this.currentUser = currentUser;
    }

    @GetMapping("/scale")
    public List<GradeScale> scale() {
        return grades.scale();
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('PROFESSOR', 'ADMIN')")
    public Map<String, Integer> post(@Valid @RequestBody PostGradesRequest request) {
        return Map.of("posted", grades.postGrades(request, currentUser.id(), currentUser.isAdmin()));
    }

    @GetMapping("/transcript")
    public Transcript myTranscript() {
        if (!currentUser.isStudent()) throw new ForbiddenException("Only students have a transcript");
        return grades.transcript(students.studentIdForUser(currentUser.id()));
    }

    @GetMapping("/transcript/{studentId}")
    @PreAuthorize("hasAnyRole('ADMIN','ADVISOR')")
    public Transcript transcript(@PathVariable long studentId) {
        studentAccess.requireView(studentId);
        return grades.transcript(studentId);
    }
}

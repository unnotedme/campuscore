package com.campuscore.student;

import com.campuscore.common.CurrentUser;
import com.campuscore.student.StudentDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/students")
public class StudentController {
    private final StudentService students;
    private final StudentStatusService statusService;
    private final CurrentUser currentUser;

    public StudentController(StudentService students, StudentStatusService statusService, CurrentUser currentUser) {
        this.students = students;
        this.statusService = statusService;
        this.currentUser = currentUser;
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('STUDENT')")
    public StudentDto me() {
        return students.get(students.studentIdForUser(currentUser.id()));
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('STUDENT')")
    public StudentDto updateMe(@Valid @RequestBody UpdateContactRequest request) {
        return students.updateContact(students.studentIdForUser(currentUser.id()), request);
    }

    @GetMapping("/me/status-history")
    @PreAuthorize("hasRole('STUDENT')")
    public List<StatusHistoryDto> myHistory() {
        return students.history(students.studentIdForUser(currentUser.id()));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<StudentDto> search(@RequestParam(required = false) String q,
                                   @RequestParam(required = false) StudentStatus status,
                                   @RequestParam(required = false) Long programId) {
        return students.search(q, status, programId);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public StudentDto create(@Valid @RequestBody AdminCreateRequest request) {
        return students.adminCreate(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public StudentDto get(@PathVariable long id) {
        return students.get(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public StudentDto update(@PathVariable long id, @Valid @RequestBody AdminUpdateRequest request) {
        return students.adminUpdate(id, request);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public StudentDto changeStatus(@PathVariable long id, @Valid @RequestBody ChangeStatusRequest request) {
        statusService.changeStatus(id, request.status(), request.reason(), currentUser.id());
        return students.get(id);
    }

    @GetMapping("/{id}/status-history")
    @PreAuthorize("hasRole('ADMIN')")
    public List<StatusHistoryDto> history(@PathVariable long id) {
        return students.history(id);
    }
}

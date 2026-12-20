package com.campuscore.teaching;

import com.campuscore.teaching.TeachingService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TeachingController {
    public record Decision(boolean approve, String note) {}
    public record CategoryAssignment(Long categoryId) {}

    private final TeachingService service;

    public TeachingController(TeachingService service) {
        this.service = service;
    }

    @GetMapping("/sections/{id}/categories") public List<CategoryDto> categories(@PathVariable long id) { return service.categories(id); }
    @PutMapping("/sections/{id}/categories") public List<CategoryDto> saveCategories(@PathVariable long id, @RequestBody List<CategoryInput> body) {
        return service.saveCategories(id, body);
    }
    @PutMapping("/assignments/{id}/category") public void setCategory(@PathVariable long id, @RequestBody CategoryAssignment body) {
        service.setAssignmentCategory(id, body.categoryId());
    }
    @GetMapping("/sections/{id}/gradebook") public GradebookView gradebook(@PathVariable long id) { return service.gradebook(id); }
    @GetMapping("/sections/{id}/my-grade") public MyStanding myGrade(@PathVariable long id) { return service.myStanding(id); }

    @GetMapping("/grade-changes") public List<GradeChange> gradeChanges() { return service.gradeChanges(); }
    @PostMapping("/grade-changes") public GradeChange requestChange(@RequestBody NewGradeChange r) { return service.requestGradeChange(r); }
    @PostMapping("/grade-changes/{id}/decision") public GradeChange decide(@PathVariable long id, @RequestBody Decision d) {
        return service.decideGradeChange(id, d.approve(), d.note());
    }

    @GetMapping("/sections/{id}/attendance")
    public AttendanceSheet attendance(@PathVariable long id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.attendance(id, date);
    }
    @PutMapping("/sections/{id}/attendance")
    public AttendanceSheet record(@PathVariable long id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                  @RequestBody List<AttendanceEntry> entries) {
        return service.recordAttendance(id, date, entries);
    }
    @GetMapping("/sections/{id}/attendance/summary") public List<AttendanceSummary> summary(@PathVariable long id) { return service.attendanceSummary(id); }
    @GetMapping("/sections/{id}/attendance/dates") public List<LocalDate> dates(@PathVariable long id) { return service.attendanceDates(id); }

    @GetMapping("/sections/{id}/announcements") public List<Announcement> announcements(@PathVariable long id) { return service.announcements(id); }
    @PostMapping("/sections/{id}/announcements") public Announcement announce(@PathVariable long id, @RequestBody NewAnnouncement r) {
        return service.announce(id, r);
    }
    @DeleteMapping("/announcements/{id}") public void deleteAnnouncement(@PathVariable long id) { service.deleteAnnouncement(id); }
    @GetMapping("/announcements/me") public List<Announcement> mine() { return service.myAnnouncements(); }

    @GetMapping("/evaluations/pending") public List<PendingEvaluation> pending() { return service.pendingEvaluations(); }
    @PostMapping("/sections/{id}/evaluation") public Map<String, Boolean> evaluate(@PathVariable long id, @RequestBody EvaluationInput r) {
        service.submitEvaluation(id, r);
        return Map.of("submitted", true);
    }
    @GetMapping("/sections/{id}/evaluation-results") public EvaluationResults results(@PathVariable long id) { return service.evaluationResults(id); }
}

package com.campuscore.ai;

import com.campuscore.auth.AppUser;
import com.campuscore.auth.AppUserRepository;
import com.campuscore.catalog.CatalogService;
import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.common.NotFoundException;
import com.campuscore.coursework.CourseworkDtos.AssignmentDto;
import com.campuscore.coursework.CourseworkService;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.grades.AcademicRecordRepository;
import com.campuscore.reporting.ReportingService;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gathers only the caller's own data for the assistant (AI-01). */
@Component
public class AiContextBuilder {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM HH:mm");

    private final AppUserRepository users;
    private final StudentRepository students;
    private final EnrollmentRepository enrollments;
    private final ClassSectionRepository sections;
    private final CourseworkService coursework;
    private final AcademicRecordRepository records;
    private final CatalogService catalog;
    private final ReportingService reporting;
    private final Clock clock;

    public AiContextBuilder(AppUserRepository users, StudentRepository students, EnrollmentRepository enrollments,
                            ClassSectionRepository sections, CourseworkService coursework,
                            AcademicRecordRepository records, CatalogService catalog, ReportingService reporting,
                            Clock clock) {
        this.users = users;
        this.students = students;
        this.enrollments = enrollments;
        this.sections = sections;
        this.coursework = coursework;
        this.records = records;
        this.catalog = catalog;
        this.reporting = reporting;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AiContext build(long userId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId));
        String today = LocalDate.now(clock).format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy")) + ", "
                + LocalTime.now(clock).withSecond(0).withNano(0) + " (" + clock.getZone() + ")";
        return switch (user.getRole()) {
            case STUDENT -> forStudent(user, today);
            case PROFESSOR -> forProfessor(user, today);
            case ADMIN -> forAdmin(user, today);
        };
    }

    private AiContext forStudent(AppUser user, String today) {
        Student s = students.findByUserId(user.getId()).orElseThrow();
        var gpa = records.summary(s.getId());
        List<String> profile = List.of(
                "Program: " + (s.getProgram() == null ? "none" : s.getProgram().getName()),
                "Status: " + s.getStatus(),
                "Cumulative GPA: " + (gpa.gpa() == null ? "n/a" : gpa.gpa()) + ", units earned: " + gpa.unitsEarned());

        List<String> classes = new ArrayList<>();
        for (Enrollment e : enrollments.findAllActiveForStudent(s.getId())) {
            ClassSection c = e.getSection();
            classes.add(c.label() + " " + c.getCourse().getTitle() + " — " + schedule(c)
                    + (e.getStatus() == EnrollmentStatus.WAITLISTED ? " — WAITLISTED #" + e.getWaitlistPosition() : "")
                    + ", instructor " + (c.getInstructor() == null ? "TBA" : c.getInstructor().getFullName()));
        }

        Instant now = clock.instant();
        List<String> upcoming = new ArrayList<>();
        for (AssignmentDto a : coursework.upcomingForStudent(s.getId(), now, now.plus(Duration.ofDays(14)))) {
            upcoming.add(when(a.dueAt()) + " — " + a.sectionLabel() + " " + a.type() + ": " + a.title()
                    + " (" + a.maxPoints().stripTrailingZeros().toPlainString() + " pts) — "
                    + (a.mySubmission() == null ? "NOT SUBMITTED" : "submitted"));
        }
        List<String> overdue = new ArrayList<>();
        List<String> results = new ArrayList<>();
        for (AssignmentDto a : coursework.upcomingForStudent(s.getId(), now.minus(Duration.ofDays(21)), now)) {
            if (a.mySubmission() == null) {
                overdue.add(a.sectionLabel() + " " + a.title() + " was due " + when(a.dueAt()));
            } else if (a.mySubmission().score() != null) {
                results.add(a.sectionLabel() + " " + a.title() + ": " + a.mySubmission().score().stripTrailingZeros().toPlainString()
                        + "/" + a.maxPoints().stripTrailingZeros().toPlainString()
                        + (a.mySubmission().feedback() == null ? "" : " — feedback: " + a.mySubmission().feedback()));
            }
        }
        return new AiContext("student", user.getFullName(), today, profile, classes, upcoming, overdue, results, List.of());
    }

    private AiContext forProfessor(AppUser user, String today) {
        List<ClassSection> mine = sections.findByInstructorIdOrderByTermStartDateDescCourseCodeAsc(user.getId());
        LocalDate day = LocalDate.now(clock);
        List<ClassSection> current = mine.stream().filter(s -> !s.getTerm().hasEndedBy(day)).toList();
        List<String> classes = current.stream().map(s -> s.label() + " " + s.getCourse().getTitle() + " — "
                + schedule(s) + " — " + enrollments.countBySectionIdAndStatus(s.getId(), EnrollmentStatus.ENROLLED)
                + "/" + s.getCapacity() + " enrolled, "
                + enrollments.countBySectionIdAndStatus(s.getId(), EnrollmentStatus.WAITLISTED) + " waitlisted").toList();

        Instant now = clock.instant();
        List<Long> ids = current.stream().map(ClassSection::getId).toList();
        List<String> upcoming = coursework.forSections(ids, now, now.plus(Duration.ofDays(14))).stream()
                .map(a -> when(a.dueAt()) + " — " + a.sectionLabel() + " " + a.type() + ": " + a.title()
                        + " — " + a.submissionCount() + " submitted so far").toList();
        List<String> toGrade = coursework.forSections(ids, now.minus(Duration.ofDays(60)), now.plus(Duration.ofDays(14))).stream()
                .filter(a -> a.ungradedCount() != null && a.ungradedCount() > 0)
                .map(a -> a.sectionLabel() + " " + a.title() + ": " + a.ungradedCount() + " submission(s) to grade (due "
                        + when(a.dueAt()) + ")").toList();
        return new AiContext("professor", user.getFullName(), today,
                List.of("Department: " + (user.getDepartment() == null ? "n/a" : user.getDepartment())),
                classes, upcoming, List.of(), List.of(), toGrade);
    }

    private AiContext forAdmin(AppUser user, String today) {
        List<String> profile = new ArrayList<>();
        reporting.run("status-counts", null).rows()
                .forEach(r -> profile.add("Students " + r.get("status") + ": " + r.get("students")));
        reporting.run("waitlists", null).rows()
                .forEach(r -> profile.add("Waitlist " + r.get("term") + " " + r.get("section") + ": " + r.get("waitlisted")
                        + " waiting, " + r.get("enrolled") + "/" + r.get("capacity") + " enrolled"));
        catalog.currentTerm().ifPresent(t -> profile.add("Current term: " + t.getName() + " (drop deadline "
                + t.getDropDeadline() + ", enrollment closes " + t.getEnrollmentClose() + ")"));
        return new AiContext("administrator", user.getFullName(), today, profile, List.of(), List.of(), List.of(),
                List.of(), List.of());
    }

    private String when(Instant t) {
        return WHEN.format(t.atZone(clock.getZone()));
    }

    private static String schedule(ClassSection s) {
        if (s.getMeetingDays() == null || s.getStartTime() == null) return "schedule TBA";
        return s.getMeetingDays() + " " + s.getStartTime() + "–" + s.getEndTime()
                + (s.getRoom() == null ? "" : " in " + s.getRoom());
    }

}

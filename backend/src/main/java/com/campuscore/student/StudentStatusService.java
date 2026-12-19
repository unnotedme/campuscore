package com.campuscore.student;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import com.campuscore.common.RuleViolation;
import com.campuscore.enrollment.EnrollmentService;
import com.campuscore.grades.AcademicRecordRepository;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Student lifecycle (STS-01 … STS-06). */
@Service
public class StudentStatusService {
    private final StudentRepository students;
    private final StudentStatusHistoryRepository history;
    private final EnrollmentService enrollmentService;
    private final AcademicRecordRepository records;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final Clock clock;

    public StudentStatusService(StudentRepository students, StudentStatusHistoryRepository history,
                                EnrollmentService enrollmentService, AcademicRecordRepository records,
                                SettingsService settings, NotificationService notifications, Clock clock) {
        this.students = students;
        this.history = history;
        this.enrollmentService = enrollmentService;
        this.records = records;
        this.settings = settings;
        this.notifications = notifications;
        this.clock = clock;
    }

    @Transactional
    public Student changeStatus(long studentId, StudentStatus next, String reason, Long actorUserId) {
        Student s = students.findById(studentId).orElseThrow(() -> new NotFoundException("Student", studentId));
        StudentStatus current = s.getStatus();
        if (current == next) {
            throw new BusinessRuleException("STS-02", "Student is already " + next);
        }
        // STS-02
        if (!current.canTransitionTo(next)) {
            throw new BusinessRuleException("STS-02", "Cannot change status from " + current + " to " + next
                    + ". Allowed: " + current.allowedNext());
        }
        // STS-05
        if (next == StudentStatus.GRADUATED) {
            List<RuleViolation> problems = graduationProblems(s);
            if (!problems.isEmpty()) {
                throw new BusinessRuleException("STS-05", "Graduation requirements not met", problems);
            }
        }
        if (current == StudentStatus.APPLICANT && next == StudentStatus.ACTIVE) {
            if (s.getProgram() == null) {
                throw new BusinessRuleException("STS-02", "Assign a program before admitting the applicant");
            }
            s.setAdmittedOn(LocalDate.now(clock));
        }
        apply(s, next, reason, actorUserId);
        // STS-04
        if (next.releasesSeats()) {
            enrollmentService.dropAllActiveSeats(s.getId(), "status changed to " + next);
        }
        return s;
    }

    /** STS-06: called after grades are posted. Returns the new status if it changed. */
    @Transactional
    public StudentStatus evaluateAcademicStanding(Student s) {
        BigDecimal gpa = records.summary(s.getId()).gpa();
        if (gpa == null) return null;
        BigDecimal threshold = settings.getDecimal(SettingKey.PROBATION_GPA_THRESHOLD);
        if (s.getStatus() == StudentStatus.ACTIVE && gpa.compareTo(threshold) < 0) {
            apply(s, StudentStatus.PROBATION, "Cumulative GPA " + gpa + " below " + threshold, null);
            return StudentStatus.PROBATION;
        }
        if (s.getStatus() == StudentStatus.PROBATION && gpa.compareTo(threshold) >= 0) {
            apply(s, StudentStatus.ACTIVE, "Cumulative GPA " + gpa + " restored to good standing", null);
            return StudentStatus.ACTIVE;
        }
        return null;
    }

    List<RuleViolation> graduationProblems(Student s) {
        List<RuleViolation> v = new ArrayList<>();
        var summary = records.summary(s.getId());
        if (s.getProgram() == null) {
            v.add(new RuleViolation("STS-05", "Student has no program"));
            return v;
        }
        if (summary.unitsEarned() < s.getProgram().getRequiredUnits()) {
            v.add(new RuleViolation("STS-05", "Units earned " + summary.unitsEarned() + " of "
                    + s.getProgram().getRequiredUnits() + " required"));
        }
        BigDecimal min = settings.getDecimal(SettingKey.GRADUATION_MIN_GPA);
        if (summary.gpa() == null || summary.gpa().compareTo(min) < 0) {
            v.add(new RuleViolation("STS-05", "Cumulative GPA " + summary.gpa() + " is below " + min));
        }
        return v;
    }

    private void apply(Student s, StudentStatus next, String reason, Long actorUserId) {
        StudentStatus previous = s.getStatus();
        s.setStatus(next);
        history.save(new StudentStatusHistory(s.getId(), previous, next, reason, actorUserId, clock.instant()));   // STS-03
        notifications.notify(s.getUser().getId(), "STATUS_CHANGED", "Your student status is now " + next,
                reason, "/profile");
    }
}

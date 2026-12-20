package com.campuscore.enrollment;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.common.RuleViolation;
import com.campuscore.enrollment.EnrollmentDtos.*;
import com.campuscore.grades.GradeScaleRepository;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import com.campuscore.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Enrollment, waitlist and drop processing (ENR-01 … ENR-11). */
@Service
public class EnrollmentService {
    private static final Logger log = LoggerFactory.getLogger(EnrollmentService.class);
    private static final List<EnrollmentStatus> LIVE = List.of(EnrollmentStatus.ENROLLED, EnrollmentStatus.WAITLISTED);

    private final EnrollmentRepository enrollments;
    private final ClassSectionRepository sections;
    private final StudentRepository students;
    private final GradeScaleRepository gradeScale;
    private final SettingsService settings;
    private final EnrollmentValidator validator;
    private final NotificationService notifications;
    private final RestrictionQueries restrictions;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    public EnrollmentService(EnrollmentRepository enrollments, ClassSectionRepository sections,
                             StudentRepository students, GradeScaleRepository gradeScale, SettingsService settings,
                             EnrollmentValidator validator, NotificationService notifications,
                             RestrictionQueries restrictions, Clock clock,
                             org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.restrictions = restrictions;
        this.enrollments = enrollments;
        this.sections = sections;
        this.students = students;
        this.gradeScale = gradeScale;
        this.settings = settings;
        this.validator = validator;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** "Validate my cart": runs every rule without changing anything. */
    @Transactional(readOnly = true)
    public ValidationResult validate(long studentId, long sectionId) {
        Student student = student(studentId);
        ClassSection section = sections.findById(sectionId).orElseThrow(() -> new NotFoundException("Section", sectionId));
        EnrollmentContext ctx = fullContext(student, section);
        return result(section, validator.validate(ctx), ctx);
    }

    /** ENR-01 … ENR-09. Locks the section row so the seat decision is race-free. */
    @Transactional
    public EnrollmentDto enroll(long studentId, long sectionId) {
        Student student = student(studentId);
        ClassSection section = sections.lockById(sectionId).orElseThrow(() -> new NotFoundException("Section", sectionId));
        EnrollmentContext ctx = fullContext(student, section);
        List<RuleViolation> violations = validator.validate(ctx);
        ValidationResult preview = result(section, violations, ctx);
        if (preview.outcome() == Outcome.REJECT) {
            List<RuleViolation> all = violations.isEmpty()
                    ? List.of(new RuleViolation("ENR-09", section.label() + " and its waitlist are full"))
                    : violations;
            throw new BusinessRuleException("ENROLLMENT_REJECTED", "Cannot enroll in " + section.label(), all);
        }

        Instant now = clock.instant();
        Enrollment enrollment;
        long userId = student.getUser().getId();
        if (preview.outcome() == Outcome.ENROLL) {
            if (preview.seatsAvailable() == 0) restrictions.markUsed(studentId, sectionId, "CAPACITY");   // OVR-02
            if (ctx.hasOverride("PREREQUISITE")) restrictions.markUsed(studentId, sectionId, "PREREQUISITE");
            enrollment = enrollments.save(new Enrollment(student, section, EnrollmentStatus.ENROLLED, null, now));
            notifications.notify(userId, "ENROLLED", "Enrolled in " + section.label(),
                    "You are enrolled in " + section.getCourse().getTitle() + ".", "/classes/" + section.getId());
            seatChanged(enrollment);
        } else {
            int position = enrollments.maxWaitlistPosition(sectionId) + 1;
            enrollment = enrollments.save(new Enrollment(student, section, EnrollmentStatus.WAITLISTED, position, now));
            notifications.notify(userId, "WAITLISTED", "Waitlisted for " + section.label(),
                    "The class is full. You are #" + position + " on the waitlist.", "/enrollment");
        }
        return EnrollmentDto.of(enrollment);
    }

    /**
     * ENR-10 / ENR-11. Students may drop their own seats; admins may drop anyone's.
     * After the drop deadline an enrolled seat is recorded with a W grade.
     */
    @Transactional
    public EnrollmentDto drop(long enrollmentId, long actorUserId, boolean actorIsAdmin) {
        Enrollment e = enrollments.findById(enrollmentId).orElseThrow(() -> new NotFoundException("Enrollment", enrollmentId));
        if (!actorIsAdmin && !e.getStudent().getUser().getId().equals(actorUserId)) {
            throw new ForbiddenException("You can only drop your own classes");
        }
        if (!e.isActive()) {
            throw new BusinessRuleException("ENR-10", "Only enrolled or waitlisted seats can be dropped");
        }
        if (e.getSection().getTerm().hasEndedBy(today())) {
            throw new BusinessRuleException("ENR-10", "The term has ended; contact the registrar");
        }
        ClassSection section = sections.lockById(e.getSection().getId()).orElseThrow();
        releaseSeat(e);
        promoteFromWaitlist(section);
        return EnrollmentDto.of(e);
    }

    /** STS-04: administrative drop of every live seat in terms that have not ended. */
    @Transactional
    public int dropAllActiveSeats(long studentId, String reason) {
        List<Enrollment> live = enrollments.findActiveInOpenTerms(studentId, today());
        for (Enrollment e : live) {
            ClassSection section = sections.lockById(e.getSection().getId()).orElseThrow();
            releaseSeat(e);
            promoteFromWaitlist(section);
        }
        if (!live.isEmpty()) {
            Student s = student(studentId);
            notifications.notify(s.getUser().getId(), "DROPPED", "Classes dropped",
                    live.size() + " class(es) were dropped: " + reason, "/enrollment");
        }
        return live.size();
    }

    private void releaseSeat(Enrollment e) {
        boolean wasWaitlisted = e.getStatus() == EnrollmentStatus.WAITLISTED;
        boolean late = !e.getSection().getTerm().isBeforeDropDeadline(today());
        e.drop(!wasWaitlisted && late ? "W" : null, clock.instant());
        if (wasWaitlisted) renumberWaitlist(e.getSection().getId());
        else seatChanged(e);
    }

    /**
     * ENR-11: fill free seats from the waitlist in FIFO order, skipping students who no
     * longer pass the schedule/unit-load rules (they keep their place).
     */
    @Transactional
    public int promoteFromWaitlist(ClassSection section) {
        if (!settings.getBoolean(SettingKey.WAITLIST_AUTO_PROMOTE)) return 0;
        long free = section.getCapacity() - enrollments.countBySectionIdAndStatus(section.getId(), EnrollmentStatus.ENROLLED);
        int promoted = 0;
        for (Enrollment candidate : enrollments.findBySectionIdAndStatusOrderByWaitlistPositionAsc(
                section.getId(), EnrollmentStatus.WAITLISTED)) {
            if (free <= 0) break;
            List<RuleViolation> problems = validator.validateForPromotion(context(candidate.getStudent(), section));
            if (!problems.isEmpty()) {
                log.info("Skipping waitlist promotion of student {} in {}: {}",
                        candidate.getStudent().getId(), section.label(), problems);
                continue;
            }
            candidate.enroll(clock.instant());
            seatChanged(candidate);
            free--;
            promoted++;
            notifications.notify(candidate.getStudent().getUser().getId(), "PROMOTED",
                    "You got a seat in " + section.label(),
                    "A seat opened up and you have been enrolled from the waitlist.", "/classes/" + section.getId());
        }
        if (promoted > 0) renumberWaitlist(section.getId());
        return promoted;
    }

    private void seatChanged(Enrollment e) {
        events.publishEvent(new SeatChangedEvent(e.getStudent().getId(), e.getSection().getTerm().getId()));
    }

    private void renumberWaitlist(long sectionId) {
        int position = 1;
        for (Enrollment w : enrollments.findBySectionIdAndStatusOrderByWaitlistPositionAsc(sectionId, EnrollmentStatus.WAITLISTED)) {
            w.setWaitlistPosition(position++);
        }
    }

    @Transactional(readOnly = true)
    public List<EnrollmentDto> forStudent(long studentId) {
        return enrollments.findAllForStudent(studentId).stream().map(EnrollmentDto::of).toList();
    }

    @Transactional(readOnly = true)
    public List<EnrollmentDto> roster(long sectionId, long actorUserId, boolean actorIsAdmin) {
        ClassSection section = sections.findById(sectionId).orElseThrow(() -> new NotFoundException("Section", sectionId));
        if (!actorIsAdmin && !section.isTaughtBy(actorUserId)) {
            throw new ForbiddenException("Only the instructor can view this roster");
        }
        return enrollments.findRoster(sectionId, List.of(EnrollmentStatus.ENROLLED, EnrollmentStatus.WAITLISTED,
                EnrollmentStatus.COMPLETED)).stream().map(EnrollmentDto::of).toList();
    }

    EnrollmentContext context(Student student, ClassSection section) {
        List<Enrollment> termSeats = enrollments.findForStudentInTerm(student.getId(), section.getTerm().getId(), LIVE);
        int maxUnits = student.getStatus() == StudentStatus.PROBATION
                ? settings.getInt(SettingKey.PROBATION_MAX_UNITS)
                : settings.getInt(SettingKey.MAX_UNITS_PER_TERM);
        return new EnrollmentContext(student, section, termSeats, enrollments.findGraded(student.getId()),
                gradeScale.asMap(), maxUnits, today(), clock.instant(), List.of(), null, java.util.Set.of());
    }

    /** Context including holds, appointment and overrides; waitlist promotion deliberately uses {@link #context}. */
    EnrollmentContext fullContext(Student student, ClassSection section) {
        return context(student, section).withRestrictions(
                restrictions.blockingHolds(student.getId()),
                restrictions.appointmentOpensAt(student.getId(), section.getTerm().getId()),
                restrictions.approvedOverrides(student.getId(), section.getId(), today()));
    }

    private ValidationResult result(ClassSection section, List<RuleViolation> violations, EnrollmentContext ctx) {
        long enrolled = enrollments.countBySectionIdAndStatus(section.getId(), EnrollmentStatus.ENROLLED);
        long waitlisted = enrollments.countBySectionIdAndStatus(section.getId(), EnrollmentStatus.WAITLISTED);
        long seats = Math.max(0, section.getCapacity() - enrolled);
        Outcome outcome;
        if (!violations.isEmpty()) outcome = Outcome.REJECT;
        else if (seats > 0 || ctx.hasOverride("CAPACITY")) outcome = Outcome.ENROLL;   // OVR-02: capacity override
        else if (waitlisted < section.getWaitlistCapacity()) outcome = Outcome.WAITLIST;   // ENR-09
        else outcome = Outcome.REJECT;
        return new ValidationResult(section.getId(), section.label(), outcome, violations, seats, waitlisted);
    }

    private Student student(long id) {
        return students.findById(id).orElseThrow(() -> new NotFoundException("Student", id));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}

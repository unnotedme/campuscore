package com.campuscore.enrollment;

import static com.campuscore.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.catalog.Term;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.RuleViolation;
import com.campuscore.grades.GradeScaleRepository;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import com.campuscore.student.StudentStatus;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EnrollmentServiceTest {
    @Mock EnrollmentRepository enrollments;
    @Mock ClassSectionRepository sections;
    @Mock StudentRepository students;
    @Mock GradeScaleRepository gradeScaleRepo;
    @Mock SettingsService settings;
    @Mock NotificationService notifications;
    @Mock RestrictionQueries restrictions;
    @Mock org.springframework.context.ApplicationEventPublisher events;

    EnrollmentService service;
    Term term;
    ClassSection section;
    Student ana;
    /** Live seats per student, as the repository would return them. */
    final Map<Long, List<Enrollment>> seatsByStudent = new HashMap<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new EnrollmentService(enrollments, sections, students, gradeScaleRepo, settings,
                new EnrollmentValidator(), notifications, restrictions, clock, events);
        term = openTerm();
        section = section(course("CS201", 4), term, "MW", "09:00", "10:30", 2);
        ana = student(StudentStatus.ACTIVE);

        when(gradeScaleRepo.asMap()).thenReturn(gradeScale());
        when(settings.getInt(SettingKey.MAX_UNITS_PER_TERM)).thenReturn(18);
        when(settings.getInt(SettingKey.PROBATION_MAX_UNITS)).thenReturn(12);
        when(settings.getBoolean(SettingKey.WAITLIST_AUTO_PROMOTE)).thenReturn(true);
        when(sections.findById(section.getId())).thenReturn(Optional.of(section));
        when(sections.lockById(section.getId())).thenReturn(Optional.of(section));
        when(students.findById(ana.getId())).thenReturn(Optional.of(ana));
        when(enrollments.findGraded(anyLong())).thenReturn(List.of());
        when(enrollments.findForStudentInTerm(anyLong(), anyLong(), any()))
                .thenAnswer(inv -> seatsByStudent.getOrDefault(inv.<Long>getArgument(0), List.of()));
        when(enrollments.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private void seats(long enrolled, long waitlisted) {
        when(enrollments.countBySectionIdAndStatus(section.getId(), EnrollmentStatus.ENROLLED)).thenReturn(enrolled);
        when(enrollments.countBySectionIdAndStatus(section.getId(), EnrollmentStatus.WAITLISTED)).thenReturn(waitlisted);
    }

    @Test
    void enrollsWhenASeatIsFree() {
        seats(1, 0);
        var dto = service.enroll(ana.getId(), section.getId());
        assertThat(dto.status()).isEqualTo(EnrollmentStatus.ENROLLED);
        verify(notifications).notify(eq(ana.getUser().getId()), eq("ENROLLED"), anyString(), anyString(), anyString());
    }

    @Test
    void enr09_waitlistsAtTheEndOfTheQueueWhenFull() {
        seats(2, 1);
        when(enrollments.maxWaitlistPosition(section.getId())).thenReturn(1);
        var dto = service.enroll(ana.getId(), section.getId());
        assertThat(dto.status()).isEqualTo(EnrollmentStatus.WAITLISTED);
        assertThat(dto.waitlistPosition()).isEqualTo(2);
    }

    @Test
    void enr09_rejectsWhenWaitlistIsFullToo() {
        seats(2, 2);   // waitlist capacity in fixtures is 2
        assertThatThrownBy(() -> service.enroll(ana.getId(), section.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).getViolations())
                        .extracting(RuleViolation::rule).containsExactly("ENR-09"));
        verify(enrollments, never()).save(any());
    }

    @Test
    void probationStudentsGetTheLowerUnitCap() {
        seats(0, 0);
        ana.setStatus(StudentStatus.PROBATION);
        seatsByStudent.put(ana.getId(), List.of(
                enrolled(ana, section(course("A", 4), term, "F", "08:00", "09:00", 30)),
                enrolled(ana, section(course("B", 4), term, "F", "10:00", "11:00", 30))));
        // 8 + 4 = 12: fine on probation; one more 1-unit course would not be.
        assertThat(service.validate(ana.getId(), section.getId()).outcome()).isEqualTo(EnrollmentDtos.Outcome.ENROLL);
        seatsByStudent.put(ana.getId(), new ArrayList<>(seatsByStudent.get(ana.getId())));
        seatsByStudent.get(ana.getId()).add(enrolled(ana, section(course("C", 1), term, "F", "12:00", "13:00", 30)));
        assertThat(service.validate(ana.getId(), section.getId()).violations())
                .extracting(RuleViolation::rule).containsExactly("ENR-08");
    }

    @Test
    void enr10_dropBeforeDeadlineLeavesNoGrade() {
        Enrollment seat = enrolled(ana, section);
        when(enrollments.findById(seat.getId())).thenReturn(Optional.of(seat));
        seats(1, 0);
        service.drop(seat.getId(), ana.getUser().getId(), false);
        assertThat(seat.getStatus()).isEqualTo(EnrollmentStatus.DROPPED);
        assertThat(seat.getGrade()).isNull();
    }

    @Test
    void enr10_dropAfterDeadlineRecordsW() {
        term.setDropDeadline(TODAY.minusDays(1));
        Enrollment seat = enrolled(ana, section);
        when(enrollments.findById(seat.getId())).thenReturn(Optional.of(seat));
        seats(1, 0);
        service.drop(seat.getId(), ana.getUser().getId(), false);
        assertThat(seat.getGrade()).isEqualTo("W");
    }

    @Test
    void studentsCannotDropSomeoneElsesSeat() {
        Enrollment seat = enrolled(ana, section);
        when(enrollments.findById(seat.getId())).thenReturn(Optional.of(seat));
        assertThatThrownBy(() -> service.drop(seat.getId(), 999L, false)).isInstanceOf(ForbiddenException.class);
        assertThat(seat.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
    }

    @Test
    void enr11_promotionSkipsAStudentWithATimeConflictAndPromotesTheNext() {
        Student blocked = student(StudentStatus.ACTIVE);
        Student next = student(StudentStatus.ACTIVE);
        Enrollment first = waitlisted(blocked, section, 1);
        Enrollment second = waitlisted(next, section, 2);
        // "blocked" has since enrolled in a class at the same time.
        seatsByStudent.put(blocked.getId(), List.of(enrolled(blocked, section(course("X", 3), term, "M", "09:30", "10:00", 30))));
        when(enrollments.findBySectionIdAndStatusOrderByWaitlistPositionAsc(section.getId(), EnrollmentStatus.WAITLISTED))
                .thenReturn(List.of(first, second), List.of(first));
        seats(1, 2);

        int promoted = service.promoteFromWaitlist(section);

        assertThat(promoted).isEqualTo(1);
        assertThat(second.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(first.getStatus()).isEqualTo(EnrollmentStatus.WAITLISTED);
        assertThat(first.getWaitlistPosition()).isEqualTo(1);      // renumbered, keeps the front of the line
        verify(notifications).notify(eq(next.getUser().getId()), eq("PROMOTED"), anyString(), anyString(), anyString());
    }

    @Test
    void enr11_noPromotionWhenDisabledInSettings() {
        when(settings.getBoolean(SettingKey.WAITLIST_AUTO_PROMOTE)).thenReturn(false);
        assertThat(service.promoteFromWaitlist(section)).isZero();
        verify(enrollments, never()).findBySectionIdAndStatusOrderByWaitlistPositionAsc(anyLong(), any());
    }
}

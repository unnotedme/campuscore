package com.campuscore.calendar;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.ClassSectionRepository;
import com.campuscore.catalog.Term;
import com.campuscore.catalog.TermRepository;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.coursework.CourseworkDtos.AssignmentDto;
import com.campuscore.coursework.CourseworkService;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.student.StudentRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CAL-01: one merged calendar of classes, deadlines, term dates and personal events. */
@Service
public class CalendarService {
    public enum Kind { CLASS, DEADLINE, EXAM, TERM, PERSONAL }

    public record CalendarItem(String id, String title, Instant start, Instant end, Kind kind,
                               Long sectionId, String detail, String link) {}

    public record NewEvent(@NotBlank String title, String description, @NotNull Instant startsAt, Instant endsAt) {}

    private static final Map<Character, DayOfWeek> DAYS = Map.of(
            'M', DayOfWeek.MONDAY, 'T', DayOfWeek.TUESDAY, 'W', DayOfWeek.WEDNESDAY, 'R', DayOfWeek.THURSDAY,
            'F', DayOfWeek.FRIDAY, 'S', DayOfWeek.SATURDAY, 'U', DayOfWeek.SUNDAY);

    private final CalendarEventRepository events;
    private final ClassSectionRepository sections;
    private final EnrollmentRepository enrollments;
    private final StudentRepository students;
    private final TermRepository terms;
    private final CourseworkService coursework;
    private final CurrentUser currentUser;
    private final Clock clock;

    public CalendarService(CalendarEventRepository events, ClassSectionRepository sections,
                           EnrollmentRepository enrollments, StudentRepository students, TermRepository terms,
                           CourseworkService coursework, CurrentUser currentUser, Clock clock) {
        this.events = events;
        this.sections = sections;
        this.enrollments = enrollments;
        this.students = students;
        this.terms = terms;
        this.coursework = coursework;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CalendarItem> items(Instant from, Instant to) {
        if (!from.isBefore(to) || Duration.between(from, to).toDays() > 92) {
            throw new IllegalArgumentException("Range must be positive and at most 92 days");
        }
        return itemsFor(currentUser.id(), currentUser.isStudent(), currentUser.isProfessor(), from, to);
    }

    /** Used by the signed-in calendar and by the private iCal feed (CAL-03), which has no JWT. */
    @Transactional(readOnly = true)
    public List<CalendarItem> itemsFor(long me, boolean student, boolean professor, Instant from, Instant to) {
        ZoneId zone = clock.getZone();
        List<CalendarItem> out = new ArrayList<>();

        List<ClassSection> mySections = mySections(me, student, professor);
        for (ClassSection s : mySections) out.addAll(meetings(s, from, to, zone));

        List<AssignmentDto> due = student
                ? students.findByUserId(me).map(st -> coursework.upcomingForStudent(st.getId(), from, to)).orElse(List.of())
                : coursework.forSections(mySections.stream().map(ClassSection::getId).toList(), from, to);
        for (AssignmentDto a : due) {
            boolean exam = switch (a.type()) { case TEST, EXAM, QUIZ -> true; default -> false; };
            String detail = a.mySubmission() != null ? "Submitted" : a.ungradedCount() != null
                    ? a.submissionCount() + " submitted, " + a.ungradedCount() + " to grade" : "Not submitted";
            out.add(new CalendarItem("a" + a.id(), a.sectionLabel() + ": " + a.title(), a.dueAt(), null,
                    exam ? Kind.EXAM : Kind.DEADLINE, a.sectionId(), detail, "/classes/" + a.sectionId()));
        }

        for (Term t : terms.findAll()) {
            addTermDate(out, t, "starts", t.getStartDate(), from, to, zone);
            addTermDate(out, t, "drop deadline", t.getDropDeadline(), from, to, zone);
            addTermDate(out, t, "enrollment closes", t.getEnrollmentClose(), from, to, zone);
            addTermDate(out, t, "ends", t.getEndDate(), from, to, zone);
        }

        for (CalendarEvent e : events.findByOwnerIdAndStartsAtBetweenOrderByStartsAt(me, from, to)) {
            out.add(new CalendarItem("e" + e.getId(), e.getTitle(), e.getStartsAt(), e.getEndsAt(), Kind.PERSONAL,
                    null, e.getDescription(), null));
        }
        out.sort(Comparator.comparing(CalendarItem::start));
        return out;
    }

    @Transactional
    public CalendarItem create(NewEvent r) {
        if (r.endsAt() != null && r.endsAt().isBefore(r.startsAt())) {
            throw new BusinessRuleException("CAL-01", "An event cannot end before it starts");
        }
        CalendarEvent e = events.save(new CalendarEvent(currentUser.id(), r.title().trim(), r.description(),
                r.startsAt(), r.endsAt()));
        return new CalendarItem("e" + e.getId(), e.getTitle(), e.getStartsAt(), e.getEndsAt(), Kind.PERSONAL, null,
                e.getDescription(), null);
    }

    @Transactional
    public void delete(long id) {
        CalendarEvent e = events.findById(id).orElseThrow(() -> new NotFoundException("Event", id));
        if (!e.getOwnerId().equals(currentUser.id())) throw new ForbiddenException("Not your event");
        events.delete(e);
    }

    private List<ClassSection> mySections(long me, boolean student, boolean professor) {
        if (student) {
            return students.findByUserId(me).map(st -> enrollments.findAllActiveForStudent(st.getId()).stream()
                    .filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED)
                    .map(e -> e.getSection()).toList()).orElse(List.of());
        }
        if (professor) return sections.findByInstructorIdOrderByTermStartDateDescCourseCodeAsc(me);
        return List.of();
    }

    /** Expands a section's weekly pattern into concrete meetings inside the term and the range. */
    static List<CalendarItem> meetings(ClassSection s, Instant from, Instant to, ZoneId zone) {
        List<CalendarItem> out = new ArrayList<>();
        if (s.getMeetingDays() == null || s.getStartTime() == null) return out;
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (char c : s.getMeetingDays().toCharArray()) days.add(DAYS.get(c));
        LocalDate day = max(LocalDate.ofInstant(from, zone), s.getTerm().getStartDate());
        LocalDate last = min(LocalDate.ofInstant(to, zone), s.getTerm().getEndDate());
        for (; !day.isAfter(last); day = day.plusDays(1)) {
            if (!days.contains(day.getDayOfWeek())) continue;
            Instant start = day.atTime(s.getStartTime()).atZone(zone).toInstant();
            Instant end = day.atTime(s.getEndTime()).atZone(zone).toInstant();
            if (start.isBefore(from) || !start.isBefore(to)) continue;
            out.add(new CalendarItem("c" + s.getId() + "-" + day, s.label() + " " + s.getCourse().getTitle(),
                    start, end, Kind.CLASS, s.getId(), s.getRoom(), "/classes/" + s.getId()));
        }
        return out;
    }

    private static void addTermDate(List<CalendarItem> out, Term t, String what, LocalDate date,
                                    Instant from, Instant to, ZoneId zone) {
        Instant at = date.atStartOfDay(zone).toInstant();
        if (!at.isBefore(from) && at.isBefore(to)) {
            out.add(new CalendarItem("t" + t.getId() + what.hashCode(), t.getName() + " " + what, at, null,
                    Kind.TERM, null, null, null));
        }
    }

    private static LocalDate max(LocalDate a, LocalDate b) { return a.isAfter(b) ? a : b; }
    private static LocalDate min(LocalDate a, LocalDate b) { return a.isBefore(b) ? a : b; }
}

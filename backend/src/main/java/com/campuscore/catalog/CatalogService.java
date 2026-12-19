package com.campuscore.catalog;

import com.campuscore.auth.AppUser;
import com.campuscore.auth.AppUserRepository;
import com.campuscore.auth.Role;
import com.campuscore.catalog.CatalogDtos.*;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentService;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.grades.GradeScaleRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Programs, course catalogue, terms and class sections (CAT-01 … CAT-05). */
@Service
public class CatalogService {
    private final AcademicProgramRepository programs;
    private final CourseRepository courses;
    private final TermRepository terms;
    private final ClassSectionRepository sections;
    private final EnrollmentRepository enrollments;
    private final EnrollmentService enrollmentService;
    private final AppUserRepository users;
    private final GradeScaleRepository gradeScale;
    private final Clock clock;

    public CatalogService(AcademicProgramRepository programs, CourseRepository courses, TermRepository terms,
                          ClassSectionRepository sections, EnrollmentRepository enrollments,
                          EnrollmentService enrollmentService, AppUserRepository users,
                          GradeScaleRepository gradeScale, Clock clock) {
        this.programs = programs;
        this.courses = courses;
        this.terms = terms;
        this.sections = sections;
        this.enrollments = enrollments;
        this.enrollmentService = enrollmentService;
        this.users = users;
        this.gradeScale = gradeScale;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- programs
    @Transactional(readOnly = true)
    public List<ProgramDto> programs() {
        return programs.findAllByOrderByCode().stream().map(ProgramDto::of).toList();
    }

    @Transactional
    public ProgramDto saveProgram(Long id, ProgramRequest r) {
        AcademicProgram p = id == null
                ? new AcademicProgram(r.code(), r.name(), r.degreeLevel(), r.requiredUnits())
                : programs.findById(id).orElseThrow(() -> new NotFoundException("Program", id));
        p.setCode(r.code().trim().toUpperCase());
        p.setName(r.name().trim());
        p.setDegreeLevel(r.degreeLevel());
        p.setRequiredUnits(r.requiredUnits());
        p.setActive(r.active());
        return ProgramDto.of(programs.save(p));
    }

    // ---------------------------------------------------------------- courses
    @Transactional(readOnly = true)
    public List<CourseDto> courses(String q) {
        var list = q == null || q.isBlank() ? courses.findAllByOrderByCode() : courses.search(q.trim());
        return list.stream().map(CourseDto::of).toList();
    }

    @Transactional(readOnly = true)
    public CourseDto course(long id) {
        return CourseDto.of(courses.findById(id).orElseThrow(() -> new NotFoundException("Course", id)));
    }

    @Transactional
    public CourseDto saveCourse(Long id, CourseRequest r) {
        Course c = id == null
                ? new Course(r.code(), r.title(), r.department(), r.units())
                : courses.findById(id).orElseThrow(() -> new NotFoundException("Course", id));
        c.setCode(r.code().trim().toUpperCase());
        c.setTitle(r.title().trim());
        c.setDescription(r.description());
        c.setDepartment(r.department().trim());
        c.setUnits(r.units());
        c.setActive(r.active());
        c = courses.save(c);
        if (r.prerequisites() != null) {
            c.getPrerequisites().clear();
            courses.flush();
            for (PrereqRequest pr : r.prerequisites()) {
                Course prereq = courses.findById(pr.courseId()).orElseThrow(() -> new NotFoundException("Course", pr.courseId()));
                if (prereq.getId().equals(c.getId())) {
                    throw new BusinessRuleException("CAT-03", "A course cannot be its own prerequisite");
                }
                if (requires(prereq, c.getId(), new HashSet<>())) {
                    throw new BusinessRuleException("CAT-03", "Circular prerequisite: " + prereq.getCode()
                            + " already depends on " + c.getCode());
                }
                String min = pr.minGrade().trim().toUpperCase();
                if (!gradeScale.existsById(min)) throw new BusinessRuleException("CAT-03", "Unknown grade " + min);
                c.getPrerequisites().add(new CoursePrerequisite(c, prereq, min));
            }
        }
        return CourseDto.of(c);
    }

    /** Depth-first search through the prerequisite graph. */
    private boolean requires(Course course, Long targetId, Set<Long> seen) {
        if (!seen.add(course.getId())) return false;
        for (CoursePrerequisite p : course.getPrerequisites()) {
            if (p.getPrerequisite().getId().equals(targetId) || requires(p.getPrerequisite(), targetId, seen)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- terms
    @Transactional(readOnly = true)
    public List<TermDto> terms() {
        LocalDate today = LocalDate.now(clock);
        return terms.findAllByOrderByStartDateDesc().stream().map(t -> toDto(t, today)).toList();
    }

    @Transactional(readOnly = true)
    public Optional<Term> currentTerm() {
        LocalDate today = LocalDate.now(clock);
        return terms.findFirstByStartDateLessThanEqualAndEndDateGreaterThanEqual(today, today);
    }

    @Transactional
    public TermDto saveTerm(Long id, TermRequest r) {
        if (!r.startDate().isBefore(r.endDate()) || r.enrollmentOpen().isAfter(r.enrollmentClose())
                || r.dropDeadline().isBefore(r.startDate()) || r.dropDeadline().isAfter(r.endDate())) {
            throw new BusinessRuleException("CAT-04",
                    "Dates must satisfy start < end, open ≤ close, and start ≤ drop deadline ≤ end");
        }
        Term t = id == null
                ? new Term(r.code(), r.name(), r.startDate(), r.endDate(), r.enrollmentOpen(), r.enrollmentClose(), r.dropDeadline())
                : terms.findById(id).orElseThrow(() -> new NotFoundException("Term", id));
        t.setCode(r.code().trim().toUpperCase());
        t.setName(r.name().trim());
        t.setStartDate(r.startDate());
        t.setEndDate(r.endDate());
        t.setEnrollmentOpen(r.enrollmentOpen());
        t.setEnrollmentClose(r.enrollmentClose());
        t.setDropDeadline(r.dropDeadline());
        return toDto(terms.save(t), LocalDate.now(clock));
    }

    private TermDto toDto(Term t, LocalDate today) {
        return new TermDto(t.getId(), t.getCode(), t.getName(), t.getStartDate(), t.getEndDate(),
                t.getEnrollmentOpen(), t.getEnrollmentClose(), t.getDropDeadline(),
                t.isEnrollmentOpenOn(today), !today.isBefore(t.getStartDate()) && !today.isAfter(t.getEndDate()));
    }

    // ---------------------------------------------------------------- sections
    @Transactional(readOnly = true)
    public List<SectionDto> sections(long termId, String q) {
        Map<Long, long[]> counts = seatCounts(termId);
        String needle = q == null ? "" : q.trim().toLowerCase();
        return sections.findByTermIdOrderByCourseCodeAscSectionCodeAsc(termId).stream()
                .filter(s -> needle.isEmpty()
                        || s.getCourse().getCode().toLowerCase().contains(needle)
                        || s.getCourse().getTitle().toLowerCase().contains(needle)
                        || s.getCourse().getDepartment().toLowerCase().contains(needle))
                .map(s -> toDto(s, counts.getOrDefault(s.getId(), new long[2])))
                .toList();
    }

    @Transactional(readOnly = true)
    public SectionDto section(long id) {
        ClassSection s = sections.findById(id).orElseThrow(() -> new NotFoundException("Section", id));
        return toDto(s, new long[]{
                enrollments.countBySectionIdAndStatus(id, EnrollmentStatus.ENROLLED)
                        + enrollments.countBySectionIdAndStatus(id, EnrollmentStatus.COMPLETED),
                enrollments.countBySectionIdAndStatus(id, EnrollmentStatus.WAITLISTED)});
    }

    @Transactional(readOnly = true)
    public List<SectionDto> teaching(long instructorId) {
        return sections.findByInstructorIdOrderByTermStartDateDescCourseCodeAsc(instructorId).stream()
                .map(s -> section(s.getId())).toList();
    }

    @Transactional
    public SectionDto saveSection(Long id, SectionRequest r) {
        if ((r.startTime() == null) != (r.endTime() == null)
                || (r.startTime() != null && !r.startTime().isBefore(r.endTime()))) {
            throw new BusinessRuleException("CAT-05", "Start time must be before end time");
        }
        Course course = courses.findById(r.courseId()).orElseThrow(() -> new NotFoundException("Course", r.courseId()));
        Term term = terms.findById(r.termId()).orElseThrow(() -> new NotFoundException("Term", r.termId()));
        ClassSection s = id == null
                ? new ClassSection(course, term, r.sectionCode(), r.capacity(), r.waitlistCapacity())
                : sections.lockById(id).orElseThrow(() -> new NotFoundException("Section", id));
        int previousCapacity = id == null ? r.capacity() : s.getCapacity();
        if (id != null) {
            long enrolled = enrollments.countBySectionIdAndStatus(id, EnrollmentStatus.ENROLLED);
            if (r.capacity() < enrolled) {
                throw new BusinessRuleException("CAT-05", "Capacity cannot be lower than the " + enrolled + " students already enrolled");
            }
        }
        s.setCourse(course);
        s.setTerm(term);
        s.setSectionCode(r.sectionCode().trim().toUpperCase());
        s.setInstructor(instructor(r.instructorId()));
        s.setMeetingDays(r.meetingDays() == null || r.meetingDays().isBlank() ? null : r.meetingDays());
        s.setStartTime(r.startTime());
        s.setEndTime(r.endTime());
        s.setRoom(r.room());
        s.setCapacity(r.capacity());
        s.setWaitlistCapacity(r.waitlistCapacity());
        if (r.status() != null) s.setStatus(r.status());
        s = sections.save(s);
        if (r.capacity() > previousCapacity) enrollmentService.promoteFromWaitlist(s);   // ENR-11
        return section(s.getId());
    }

    private AppUser instructor(Long id) {
        if (id == null) return null;
        AppUser u = users.findById(id).orElseThrow(() -> new NotFoundException("User", id));
        if (u.getRole() != Role.PROFESSOR) throw new BusinessRuleException("CAT-05", u.getFullName() + " is not a professor");
        return u;
    }

    private Map<Long, long[]> seatCounts(long termId) {
        Map<Long, long[]> counts = new HashMap<>();
        for (Object[] row : enrollments.seatCountsForTerm(termId)) {
            long[] c = counts.computeIfAbsent((Long) row[0], k -> new long[2]);
            if (row[1] == EnrollmentStatus.WAITLISTED) c[1] += (Long) row[2];
            else c[0] += (Long) row[2];
        }
        return counts;
    }

    private SectionDto toDto(ClassSection s, long[] counts) {
        Course c = s.getCourse();
        return new SectionDto(s.getId(), c.getId(), c.getCode(), c.getTitle(), c.getDepartment(), c.getUnits(),
                s.getTerm().getId(), s.getTerm().getCode(), s.getSectionCode(), s.label(),
                s.getInstructor() == null ? null : s.getInstructor().getId(),
                s.getInstructor() == null ? null : s.getInstructor().getFullName(),
                s.getMeetingDays(), s.getStartTime(), s.getEndTime(), s.getRoom(), s.getCapacity(),
                s.getWaitlistCapacity(), s.getStatus(), counts[0], counts[1]);
    }
}

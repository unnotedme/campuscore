package com.campuscore;

import com.campuscore.auth.AppUser;
import com.campuscore.auth.Role;
import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.Course;
import com.campuscore.catalog.CoursePrerequisite;
import com.campuscore.catalog.Term;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.grades.GradeScale;
import com.campuscore.student.Student;
import com.campuscore.student.StudentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.test.util.ReflectionTestUtils;

/** In-memory domain objects for unit tests (no database). */
public final class Fixtures {
    private static final AtomicLong IDS = new AtomicLong(1000);

    public static final LocalDate TODAY = LocalDate.of(2027, 1, 20);
    public static final Instant NOW = Instant.parse("2027-01-20T15:00:00Z");

    private Fixtures() {}

    public static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", IDS.incrementAndGet());
        return entity;
    }

    public static Map<String, GradeScale> gradeScale() {
        return Map.ofEntries(
                g("A", "4.00", true, true, 1), g("A-", "3.70", true, true, 2), g("B+", "3.30", true, true, 3),
                g("B", "3.00", true, true, 4), g("B-", "2.70", true, true, 5), g("C+", "2.30", true, true, 6),
                g("C", "2.00", true, true, 7), g("C-", "1.70", true, true, 8), g("D", "1.00", true, true, 9),
                g("F", "0.00", true, false, 10), g("W", "0.00", false, false, 11), g("I", "0.00", false, false, 12));
    }

    private static Map.Entry<String, GradeScale> g(String l, String p, boolean gpa, boolean pass, int o) {
        return Map.entry(l, new GradeScale(l, new BigDecimal(p), gpa, pass, o));
    }

    public static Student student(StudentStatus status) {
        AppUser user = withId(new AppUser("s" + IDS.get() + "@x.edu", "hash", "Student " + IDS.get(), Role.STUDENT));
        Student s = withId(new Student(user, "S" + IDS.get()));
        s.setStatus(status);
        return s;
    }

    public static AppUser professor() {
        return withId(new AppUser("p" + IDS.get() + "@x.edu", "hash", "Prof " + IDS.get(), Role.PROFESSOR));
    }

    /** A term in session with enrollment open on {@link #TODAY}. */
    public static Term openTerm() {
        return withId(new Term("2027SP", "Spring 2027", TODAY.minusDays(10), TODAY.plusDays(100),
                TODAY.minusDays(40), TODAY.plusDays(5), TODAY.plusDays(14)));
    }

    public static Term pastTerm() {
        return withId(new Term("2026FA", "Fall 2026", TODAY.minusDays(160), TODAY.minusDays(40),
                TODAY.minusDays(200), TODAY.minusDays(150), TODAY.minusDays(140)));
    }

    public static Course course(String code, int units) {
        return withId(new Course(code, code + " title", "Dept", units));
    }

    public static Course courseRequiring(String code, int units, Course prereq, String minGrade) {
        Course c = course(code, units);
        c.getPrerequisites().add(new CoursePrerequisite(c, prereq, minGrade));
        return c;
    }

    public static ClassSection section(Course course, Term term, String days, String start, String end, int capacity) {
        ClassSection s = withId(new ClassSection(course, term, "01", capacity, 2));
        s.setMeetingDays(days);
        s.setStartTime(start == null ? null : LocalTime.parse(start));
        s.setEndTime(end == null ? null : LocalTime.parse(end));
        return s;
    }

    public static Enrollment enrolled(Student s, ClassSection section) {
        return withId(new Enrollment(s, section, EnrollmentStatus.ENROLLED, null, NOW));
    }

    public static Enrollment waitlisted(Student s, ClassSection section, int position) {
        return withId(new Enrollment(s, section, EnrollmentStatus.WAITLISTED, position, NOW));
    }

    public static Enrollment completed(Student s, ClassSection section, String grade) {
        Enrollment e = withId(new Enrollment(s, section, EnrollmentStatus.ENROLLED, null, NOW));
        e.complete(grade, NOW);
        return e;
    }
}

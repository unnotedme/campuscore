package com.campuscore.enrollment;

import static com.campuscore.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.Course;
import com.campuscore.catalog.Term;
import com.campuscore.common.RuleViolation;
import com.campuscore.student.Student;
import com.campuscore.student.StudentStatus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class EnrollmentValidatorTest {
    private final EnrollmentValidator validator = new EnrollmentValidator();
    private Term term;
    private Term past;
    private Student student;
    private Course cs101;
    private Course cs201;
    private ClassSection cs201Section;
    private List<Enrollment> termSeats;
    private List<Enrollment> history;
    private int maxUnits;

    @BeforeEach
    void setUp() {
        term = openTerm();
        past = pastTerm();
        student = student(StudentStatus.ACTIVE);
        cs101 = course("CS101", 4);
        cs201 = courseRequiring("CS201", 4, cs101, "C");
        cs201Section = section(cs201, term, "MW", "09:00", "10:30", 30);
        termSeats = new ArrayList<>();
        history = new ArrayList<>(List.of(completed(student, section(cs101, past, "MWF", "09:00", "09:50", 30), "B")));
        maxUnits = 18;
    }

    private List<String> rulesFor(ClassSection section) {
        var ctx = new EnrollmentContext(student, section, termSeats, history, gradeScale(), maxUnits, TODAY);
        return validator.validate(ctx).stream().map(RuleViolation::rule).toList();
    }

    @Test
    @DisplayName("A student meeting every rule has no violations")
    void happyPath() {
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = StudentStatus.class, names = {"APPLICANT", "ON_LEAVE", "SUSPENDED", "WITHDRAWN", "GRADUATED"})
    @DisplayName("ENR-01: only ACTIVE or PROBATION students may enroll")
    void enr01_statusMustAllowEnrollment(StudentStatus status) {
        student.setStatus(status);
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-01");
    }

    @Test
    void enr01_probationIsAllowed() {
        student.setStatus(StudentStatus.PROBATION);
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @Test
    @DisplayName("ENR-02: closed or cancelled sections reject enrollment")
    void enr02_sectionMustBeOpen() {
        cs201Section.setStatus(ClassSection.Status.CANCELLED);
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-02");
    }

    @Test
    @DisplayName("ENR-03: outside the enrollment window")
    void enr03_enrollmentWindow() {
        term.setEnrollmentClose(TODAY.minusDays(1));
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-03");
    }

    @Test
    void enr03_windowBoundariesAreInclusive() {
        term.setEnrollmentClose(TODAY);
        assertThat(rulesFor(cs201Section)).isEmpty();
        term.setEnrollmentOpen(TODAY);
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @Test
    @DisplayName("ENR-04: no second seat in another section of the same course")
    void enr04_duplicateCourseInTerm() {
        ClassSection other = section(cs201, term, "TR", "14:00", "15:30", 30);
        termSeats.add(waitlisted(student, other, 1));
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-04");
    }

    @Test
    @DisplayName("ENR-05: cannot retake a passed course, but can retake a failed one")
    void enr05_noRetakeOfPassedCourse() {
        ClassSection cs101Now = section(cs101, term, "TR", "08:00", "09:00", 30);
        assertThat(rulesFor(cs101Now)).containsExactly("ENR-05");

        history.clear();
        history.add(completed(student, section(cs101, past, "MWF", "09:00", "09:50", 30), "F"));
        assertThat(rulesFor(cs101Now)).isEmpty();
    }

    @Test
    @DisplayName("ENR-06: prerequisite missing")
    void enr06_missingPrerequisite() {
        history.clear();
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-06");
    }

    @Test
    @DisplayName("ENR-06: prerequisite grade below the minimum (C- < C)")
    void enr06_gradeBelowMinimum() {
        history.clear();
        history.add(completed(student, section(cs101, past, "MWF", "09:00", "09:50", 30), "C-"));
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-06");
    }

    @Test
    void enr06_gradeExactlyAtMinimumPasses() {
        history.clear();
        history.add(completed(student, section(cs101, past, "MWF", "09:00", "09:50", 30), "C"));
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @Test
    void enr06_withdrawalDoesNotSatisfyPrerequisite() {
        history.clear();
        Enrollment w = enrolled(student, section(cs101, past, "MWF", "09:00", "09:50", 30));
        w.drop("W", NOW);
        history.add(w);
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-06");
    }

    @Test
    @DisplayName("ENR-07: overlapping meeting times on a shared day")
    void enr07_timeConflict() {
        termSeats.add(enrolled(student, section(course("MATH201", 3), term, "W", "10:00", "11:00", 30)));
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-07");
    }

    @Test
    void enr07_backToBackIsNotAConflict() {
        termSeats.add(enrolled(student, section(course("MATH201", 3), term, "MW", "10:30", "11:30", 30)));
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @Test
    void enr07_waitlistedSeatsDoNotBlock() {
        termSeats.add(waitlisted(student, section(course("MATH201", 3), term, "MW", "09:30", "10:00", 30), 1));
        assertThat(rulesFor(cs201Section)).isEmpty();
    }

    @Test
    @DisplayName("ENR-08: unit cap")
    void enr08_unitLimit() {
        maxUnits = 10;
        termSeats.add(enrolled(student, section(course("A", 4), term, "F", "08:00", "09:00", 30)));
        termSeats.add(enrolled(student, section(course("B", 3), term, "F", "10:00", "11:00", 30)));
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-08");    // 7 + 4 = 11 > 10

        maxUnits = 11;
        assertThat(rulesFor(cs201Section)).isEmpty();                     // exactly at the cap
    }

    @Test
    @DisplayName("All violations are reported together")
    void collectsEveryViolation() {
        student.setStatus(StudentStatus.SUSPENDED);
        term.setEnrollmentClose(TODAY.minusDays(1));
        history.clear();
        assertThat(rulesFor(cs201Section)).containsExactly("ENR-01", "ENR-03", "ENR-06");
    }

    @Test
    @DisplayName("Promotion re-checks only status, schedule and load")
    void promotionChecksSubset() {
        history.clear();   // prerequisite missing, but that was checked when they joined the waitlist
        termSeats.add(enrolled(student, section(course("X", 3), term, "M", "09:15", "09:45", 30)));
        var ctx = new EnrollmentContext(student, cs201Section, termSeats, history, gradeScale(), maxUnits, TODAY);
        assertThat(validator.validateForPromotion(ctx)).extracting(RuleViolation::rule).containsExactly("ENR-07");
    }
}

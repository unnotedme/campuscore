package com.campuscore.enrollment;

import com.campuscore.catalog.ClassSection;
import com.campuscore.catalog.CoursePrerequisite;
import com.campuscore.common.RuleViolation;
import com.campuscore.grades.GradeScale;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Enrollment business rules ENR-01 … ENR-08, ENR-12 (holds) and ENR-13 (appointments). Collects every violation rather than stopping
 * at the first, so the student sees all problems with a request at once.
 */
@Component
public class EnrollmentValidator {

    public List<RuleViolation> validate(EnrollmentContext ctx) {
        List<RuleViolation> v = new ArrayList<>();
        ClassSection section = ctx.section();

        // ENR-01
        if (!ctx.student().getStatus().canEnroll()) {
            v.add(new RuleViolation("ENR-01",
                    "Students with status " + ctx.student().getStatus() + " cannot enroll"));
        }
        // ENR-02
        if (section.getStatus() != ClassSection.Status.OPEN) {
            v.add(new RuleViolation("ENR-02", section.label() + " is " + section.getStatus()));
        }
        // ENR-03
        if (!section.getTerm().isEnrollmentOpenOn(ctx.today())) {
            v.add(new RuleViolation("ENR-03", "Enrollment for " + section.getTerm().getName() + " is open from "
                    + section.getTerm().getEnrollmentOpen() + " to " + section.getTerm().getEnrollmentClose()));
        }
        // ENR-04
        ctx.termSeats().stream()
                .filter(e -> e.getSection().getCourse().getId().equals(section.getCourse().getId()))
                .findFirst()
                .ifPresent(e -> v.add(new RuleViolation("ENR-04",
                        "Already " + e.getStatus().name().toLowerCase() + " in " + e.getSection().label())));
        // ENR-05
        boolean alreadyPassed = ctx.history().stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.COMPLETED)
                .filter(e -> e.getSection().getCourse().getId().equals(section.getCourse().getId()))
                .anyMatch(e -> grade(ctx, e.getGrade()).isPassing());
        if (alreadyPassed) {
            v.add(new RuleViolation("ENR-05", section.getCourse().getCode() + " has already been completed"));
        }
        // ENR-06 (waived by an approved PREREQUISITE override, OVR-02)
        java.util.Collection<CoursePrerequisite> prereqs = ctx.hasOverride("PREREQUISITE")
                ? List.of() : section.getCourse().getPrerequisites();
        for (CoursePrerequisite prereq : prereqs) {
            GradeScale minimum = grade(ctx, prereq.getMinGrade());
            boolean met = ctx.history().stream()
                    .filter(e -> e.getStatus() == EnrollmentStatus.COMPLETED)
                    .filter(e -> e.getSection().getCourse().getId().equals(prereq.getPrerequisite().getId()))
                    .anyMatch(e -> grade(ctx, e.getGrade()).meets(minimum));
            if (!met) {
                v.add(new RuleViolation("ENR-06", "Prerequisite " + prereq.getPrerequisite().getCode()
                        + " with grade " + prereq.getMinGrade() + " or better is required"));
            }
        }
        // ENR-12
        ctx.blockingHolds().forEach(h -> v.add(new RuleViolation("ENR-12", "Hold on your record — " + h)));
        // ENR-13
        if (ctx.appointmentOpensAt() != null && ctx.now().isBefore(ctx.appointmentOpensAt())) {
            v.add(new RuleViolation("ENR-13", "Your enrollment appointment opens " + ctx.appointmentOpensAt()));
        }
        v.addAll(scheduleAndLoad(ctx));
        return v;
    }

    /** ENR-01, ENR-07, ENR-08 only: re-checked when promoting someone off the waitlist (ENR-11). */
    public List<RuleViolation> validateForPromotion(EnrollmentContext ctx) {
        List<RuleViolation> v = new ArrayList<>();
        if (!ctx.student().getStatus().canEnroll()) {
            v.add(new RuleViolation("ENR-01", "Student status " + ctx.student().getStatus() + " cannot enroll"));
        }
        v.addAll(scheduleAndLoad(ctx));
        return v;
    }

    private List<RuleViolation> scheduleAndLoad(EnrollmentContext ctx) {
        List<RuleViolation> v = new ArrayList<>();
        ClassSection section = ctx.section();
        List<Enrollment> enrolled = ctx.termSeats().stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED)
                .filter(e -> !Objects.equals(e.getSection().getId(), section.getId()))
                .toList();
        // ENR-07
        enrolled.stream()
                .filter(e -> e.getSection().overlaps(section))
                .forEach(e -> v.add(new RuleViolation("ENR-07", "Time conflict with " + e.getSection().label()
                        + " (" + e.getSection().getMeetingDays() + " " + e.getSection().getStartTime()
                        + "–" + e.getSection().getEndTime() + ")")));
        // ENR-08
        int currentUnits = enrolled.stream().mapToInt(e -> e.getSection().getCourse().getUnits()).sum();
        int requested = section.getCourse().getUnits();
        if (currentUnits + requested > ctx.maxUnits()) {
            v.add(new RuleViolation("ENR-08", "Enrolling would bring you to " + (currentUnits + requested)
                    + " units; the maximum is " + ctx.maxUnits()));
        }
        return v;
    }

    private static GradeScale grade(EnrollmentContext ctx, String letter) {
        GradeScale g = ctx.gradeScale().get(letter);
        if (g == null) throw new IllegalStateException("Unknown grade " + letter);
        return g;
    }
}

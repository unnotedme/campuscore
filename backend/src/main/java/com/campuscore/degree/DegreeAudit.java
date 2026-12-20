package com.campuscore.degree;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * AUD-01 … AUD-04: evaluates a student's courses against the program's requirement groups.
 * Pure logic (no database) so the rules can be unit-tested.
 */
public final class DegreeAudit {
    private DegreeAudit() {}

    public enum Progress { DONE, IN_PROGRESS, PLANNED, MISSING }
    public enum Outcome { COMPLETE, IN_PROGRESS, PLANNED, INCOMPLETE }

    /** A course on the student's record or plan. grade is null unless completed. */
    public record Taken(long courseId, String code, int units, Progress progress, String grade, String termCode) {}

    public record Requirement(long id, String name, String description, Integer minCourses, Integer minUnits,
                              String minGrade, List<CourseRef> courses) {}
    public record CourseRef(long courseId, String code, String title, int units) {}

    public record CourseLine(long courseId, String code, String title, int units, Progress progress,
                             String grade, String termCode, String note) {}
    public record RequirementResult(long id, String name, String description, Integer minCourses, Integer minUnits,
                                    String minGrade, int coursesDone, int unitsDone, Outcome outcome,
                                    List<CourseLine> courses) {}
    public record Result(String programCode, String programName, int requiredUnits, int unitsEarned,
                         int unitsInProgress, int unitsPlanned, BigDecimal gpa, BigDecimal minGpa, boolean gpaMet,
                         int percentComplete, boolean eligibleToGraduate, List<RequirementResult> requirements) {}

    /**
     * @param points grade letter → grade points, used to compare a grade with a requirement's minimum.
     *               A letter that does not count in the GPA (W, I) never satisfies a requirement.
     */
    public static RequirementResult evaluate(Requirement req, Map<Long, Taken> record, Map<String, BigDecimal> points,
                                             Collection<String> nonGpaLetters) {
        BigDecimal floor = points.getOrDefault(req.minGrade(), BigDecimal.ZERO);
        List<CourseLine> lines = new ArrayList<>();
        int doneCourses = 0, doneUnits = 0, ipCourses = 0, ipUnits = 0, planCourses = 0, planUnits = 0;
        for (CourseRef c : req.courses()) {
            Taken t = record.get(c.courseId());
            Progress p = Progress.MISSING;
            String note = null;
            if (t != null) {
                p = t.progress();
                if (p == Progress.DONE) {
                    boolean meets = t.grade() != null && !nonGpaLetters.contains(t.grade())
                            && points.getOrDefault(t.grade(), BigDecimal.ZERO).compareTo(floor) >= 0
                            && points.getOrDefault(t.grade(), BigDecimal.ZERO).signum() > 0;
                    if (!meets) {
                        p = Progress.MISSING;
                        note = "Grade " + t.grade() + " is below the required " + req.minGrade();
                    }
                }
            }
            switch (p) {
                case DONE -> { doneCourses++; doneUnits += c.units(); }
                case IN_PROGRESS -> { ipCourses++; ipUnits += c.units(); }
                case PLANNED -> { planCourses++; planUnits += c.units(); }
                default -> { }
            }
            lines.add(new CourseLine(c.courseId(), c.code(), c.title(), c.units(), p,
                    t == null ? null : t.grade(), t == null ? null : t.termCode(), note));
        }
        Outcome outcome;
        if (met(req, doneCourses, doneUnits)) outcome = Outcome.COMPLETE;
        else if (met(req, doneCourses + ipCourses, doneUnits + ipUnits)) outcome = Outcome.IN_PROGRESS;
        else if (met(req, doneCourses + ipCourses + planCourses, doneUnits + ipUnits + planUnits)) outcome = Outcome.PLANNED;
        else outcome = Outcome.INCOMPLETE;
        return new RequirementResult(req.id(), req.name(), req.description(), req.minCourses(), req.minUnits(),
                req.minGrade(), doneCourses, doneUnits, outcome, lines);
    }

    static boolean met(Requirement r, int courses, int units) {
        return (r.minCourses() == null || courses >= r.minCourses()) && (r.minUnits() == null || units >= r.minUnits());
    }

    /** AUD-03: graduation needs every requirement complete, the unit total and the minimum GPA. */
    public static boolean eligible(List<RequirementResult> reqs, int unitsEarned, int requiredUnits, boolean gpaMet) {
        return gpaMet && unitsEarned >= requiredUnits && reqs.stream().allMatch(r -> r.outcome() == Outcome.COMPLETE);
    }

    public static int percent(int earned, int required) {
        return required <= 0 ? 0 : Math.min(100, Math.round(100f * earned / required));
    }
}

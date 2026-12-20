package com.campuscore.degree;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.NotFoundException;
import com.campuscore.common.RuleViolation;
import com.campuscore.degree.DegreeAudit.*;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import com.campuscore.student.StudentAccess;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Degree audit (AUD-*) and the multi-term academic plan (PLN-*). */
@Service
public class DegreeService {
    public record PlanItem(long id, long termId, String termCode, String termName, long courseId, String courseCode,
                           String courseTitle, int units, List<String> warnings) {}
    public record PlanTerm(long termId, String termCode, String termName, int units, List<PlanItem> items) {}
    public record Plan(long studentId, String status, String comment, String reviewedBy, List<PlanTerm> terms,
                       List<RuleViolation> warnings) {}
    public record PlanTermOption(long id, String code, String name) {}

    private final JdbcClient jdbc;
    private final SettingsService settings;
    private final StudentAccess access;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final Clock clock;

    public DegreeService(JdbcClient jdbc, SettingsService settings, StudentAccess access, CurrentUser currentUser,
                         NotificationService notifications, Clock clock) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.access = access;
        this.currentUser = currentUser;
        this.notifications = notifications;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ audit

    @Transactional(readOnly = true)
    public Result audit(long studentId) {
        access.requireView(studentId);
        record Prog(long id, String code, String name, int requiredUnits) {}
        Prog prog = jdbc.sql("""
                SELECT p.id, p.code, p.name, p.required_units FROM student s JOIN academic_program p ON p.id = s.program_id
                WHERE s.id = ?""").param(studentId).query(Prog.class).optional()
                .orElseThrow(() -> new BusinessRuleException("AUD-01", "The student is not admitted to a program"));

        Map<String, BigDecimal> points = new HashMap<>();
        Set<String> nonGpa = new HashSet<>();
        jdbc.sql("SELECT letter, points, counts_in_gpa FROM grade_scale").query((rs, i) -> {
            points.put(rs.getString(1), rs.getBigDecimal(2));
            if (!rs.getBoolean(3)) nonGpa.add(rs.getString(1));
            return null;
        }).list();

        Map<Long, Taken> record = record(studentId, points);

        Map<Long, List<CourseRef>> coursesByReq = new HashMap<>();
        jdbc.sql("""
                SELECT rc.requirement_id, c.id, c.code, c.title, c.units FROM program_requirement_course rc
                JOIN program_requirement r ON r.id = rc.requirement_id JOIN course c ON c.id = rc.course_id
                WHERE r.program_id = ? ORDER BY c.code""").param(prog.id()).query((rs, i) -> {
            coursesByReq.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                    .add(new CourseRef(rs.getLong(2), rs.getString(3), rs.getString(4), rs.getInt(5)));
            return null;
        }).list();
        List<RequirementResult> results = jdbc.sql("""
                SELECT id, name, description, min_courses, min_units, min_grade FROM program_requirement
                WHERE program_id = ? ORDER BY sort_order, name""").param(prog.id())
                .query((rs, i) -> new Requirement(rs.getLong(1), rs.getString(2), rs.getString(3),
                        (Integer) rs.getObject(4), (Integer) rs.getObject(5), rs.getString(6),
                        coursesByReq.getOrDefault(rs.getLong(1), List.of())))
                .list().stream().map(r -> DegreeAudit.evaluate(r, record, points, nonGpa)).toList();

        record Totals(Integer unitsEarned, BigDecimal gpa) {}
        Totals totals = jdbc.sql("SELECT units_earned, gpa FROM v_student_gpa WHERE student_id = ?").param(studentId)
                .query(Totals.class).single();
        int earned = totals.unitsEarned() == null ? 0 : totals.unitsEarned();
        int inProgress = record.values().stream().filter(t -> t.progress() == Progress.IN_PROGRESS).mapToInt(Taken::units).sum();
        int planned = record.values().stream().filter(t -> t.progress() == Progress.PLANNED).mapToInt(Taken::units).sum();
        BigDecimal minGpa = settings.getDecimal(SettingKey.GRADUATION_MIN_GPA);
        boolean gpaMet = totals.gpa() != null && totals.gpa().compareTo(minGpa) >= 0;
        return new Result(prog.code(), prog.name(), prog.requiredUnits(), earned, inProgress, planned, totals.gpa(), minGpa,
                gpaMet, DegreeAudit.percent(earned, prog.requiredUnits()),
                DegreeAudit.eligible(results, earned, prog.requiredUnits(), gpaMet), results);
    }

    /** Best attempt per course: a completed passing grade beats in-progress beats planned. */
    private Map<Long, Taken> record(long studentId, Map<String, BigDecimal> points) {
        Map<Long, Taken> out = new HashMap<>();
        jdbc.sql("""
                SELECT course_id, code, units, progress, grade, term_code FROM v_course_progress WHERE student_id = ?
                UNION ALL
                SELECT c.id, c.code, c.units, 'PLANNED', NULL, t.code FROM academic_plan_item p
                JOIN course c ON c.id = p.course_id JOIN term t ON t.id = p.term_id WHERE p.student_id = ?""")
                .params(studentId, studentId)
                .query((rs, i) -> new Taken(rs.getLong(1), rs.getString(2), rs.getInt(3),
                        Progress.valueOf(rs.getString(4)), rs.getString(5), rs.getString(6)))
                .list().forEach(t -> out.merge(t.courseId(), t, (a, b) -> better(a, b, points) ? a : b));
        return out;
    }

    private static boolean better(Taken a, Taken b, Map<String, BigDecimal> points) {
        if (a.progress() != b.progress()) return a.progress().ordinal() < b.progress().ordinal();
        if (a.grade() == null || b.grade() == null) return a.grade() != null;
        return points.getOrDefault(a.grade(), BigDecimal.ZERO).compareTo(points.getOrDefault(b.grade(), BigDecimal.ZERO)) >= 0;
    }

    // ------------------------------------------------------------------ plan

    @Transactional(readOnly = true)
    public Plan plan(long studentId) {
        access.requireView(studentId);
        record Head(String status, String comment, String reviewedBy) {}
        Head head = jdbc.sql("""
                SELECT p.status, p.comment, u.full_name AS reviewed_by FROM academic_plan p
                LEFT JOIN app_user u ON u.id = p.reviewed_by WHERE p.student_id = ?""")
                .param(studentId).query(Head.class).optional().orElse(new Head("DRAFT", null, null));

        record Row(long id, long termId, String termCode, String termName, LocalDate startDate, long courseId,
                   String courseCode, String courseTitle, int units) {}
        List<Row> rows = jdbc.sql("""
                SELECT p.id, t.id AS term_id, t.code AS term_code, t.name AS term_name, t.start_date, c.id AS course_id,
                       c.code AS course_code, c.title AS course_title, c.units
                FROM academic_plan_item p JOIN term t ON t.id = p.term_id JOIN course c ON c.id = p.course_id
                WHERE p.student_id = ? ORDER BY t.start_date, c.code""").param(studentId).query(Row.class).list();

        Map<Long, LocalDate> plannedStart = rows.stream().collect(Collectors.toMap(Row::courseId, Row::startDate, (a, b) -> a));
        Set<Long> satisfied = satisfiedCourses(studentId);
        Map<Long, List<String[]>> prereqs = prerequisites();
        List<RuleViolation> warnings = new ArrayList<>();
        Map<Long, PlanTerm> terms = new LinkedHashMap<>();
        for (Row r : rows) {
            List<String> w = new ArrayList<>();
            for (String[] pre : prereqs.getOrDefault(r.courseId(), List.of())) {
                long preId = Long.parseLong(pre[0]);
                LocalDate preStart = plannedStart.get(preId);
                boolean ok = satisfied.contains(preId) || (preStart != null && preStart.isBefore(r.startDate()));
                if (!ok) w.add("Needs " + pre[1] + " in an earlier term");
            }
            w.forEach(msg -> warnings.add(new RuleViolation("PLN-04", r.courseCode() + " (" + r.termCode() + "): " + msg)));
            PlanTerm t = terms.computeIfAbsent(r.termId(), k -> new PlanTerm(r.termId(), r.termCode(), r.termName(), 0, new ArrayList<>()));
            t.items().add(new PlanItem(r.id(), r.termId(), r.termCode(), r.termName(), r.courseId(), r.courseCode(),
                    r.courseTitle(), r.units(), w));
        }
        int max = settings.getInt(SettingKey.MAX_UNITS_PER_TERM);
        List<PlanTerm> out = new ArrayList<>();
        for (PlanTerm t : terms.values()) {
            int units = t.items().stream().mapToInt(PlanItem::units).sum();
            if (units > max) warnings.add(new RuleViolation("PLN-05", t.termCode() + ": " + units + " units planned, more than the " + max + "-unit limit"));
            out.add(new PlanTerm(t.termId(), t.termCode(), t.termName(), units, t.items()));
        }
        return new Plan(studentId, head.status(), head.comment(), head.reviewedBy(), out, warnings);
    }

    /** Courses completed with a passing grade, or in progress now. */
    private Set<Long> satisfiedCourses(long studentId) {
        return new HashSet<>(jdbc.sql("""
                SELECT v.course_id FROM v_course_progress v LEFT JOIN grade_scale g ON g.letter = v.grade
                WHERE v.student_id = ? AND (v.progress = 'IN_PROGRESS' OR g.passing)""")
                .param(studentId).query(Long.class).list());
    }

    private Map<Long, List<String[]>> prerequisites() {
        Map<Long, List<String[]>> out = new HashMap<>();
        jdbc.sql("SELECT p.course_id, p.prerequisite_id, c.code FROM course_prerequisite p JOIN course c ON c.id = p.prerequisite_id")
                .query((rs, i) -> out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new String[]{String.valueOf(rs.getLong(2)), rs.getString(3)})).list();
        return out;
    }

    public List<PlanTermOption> planTerms() {
        return jdbc.sql("SELECT id, code, name FROM term WHERE end_date >= ? ORDER BY start_date")
                .param(LocalDate.now(clock)).query(PlanTermOption.class).list();
    }

    /** PLN-01/02/03: add a course to a future term of the plan. */
    @Transactional
    public Plan addItem(long studentId, long termId, long courseId) {
        requireOwnerOrAdvisor(studentId);
        LocalDate end = jdbc.sql("SELECT end_date FROM term WHERE id = ?").param(termId).query(LocalDate.class)
                .optional().orElseThrow(() -> new NotFoundException("Term", termId));
        if (end.isBefore(LocalDate.now(clock))) throw new BusinessRuleException("PLN-01", "You can only plan current or future terms");
        if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM course WHERE id = ? AND active)").param(courseId).query(Boolean.class).single()) {
            throw new BusinessRuleException("PLN-01", "That course is not offered");
        }
        boolean done = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM v_course_progress v LEFT JOIN grade_scale g ON g.letter = v.grade
                               WHERE v.student_id = ? AND v.course_id = ? AND (v.progress = 'IN_PROGRESS' OR g.passing))""")
                .params(studentId, courseId).query(Boolean.class).single();
        if (done) throw new BusinessRuleException("PLN-02", "You have already completed or are taking this course");
        boolean planned = jdbc.sql("SELECT EXISTS (SELECT 1 FROM academic_plan_item WHERE student_id = ? AND course_id = ?)")
                .params(studentId, courseId).query(Boolean.class).single();
        if (planned) throw new BusinessRuleException("PLN-02", "This course is already in your plan");
        jdbc.sql("INSERT INTO academic_plan_item (student_id, term_id, course_id) VALUES (?, ?, ?)").params(studentId, termId, courseId).update();
        touch(studentId);
        return plan(studentId);
    }

    @Transactional
    public Plan moveItem(long studentId, long itemId, long termId) {
        requireOwnerOrAdvisor(studentId);
        int n = jdbc.sql("UPDATE academic_plan_item SET term_id = ? WHERE id = ? AND student_id = ?").params(termId, itemId, studentId).update();
        if (n == 0) throw new NotFoundException("Plan item", itemId);
        touch(studentId);
        return plan(studentId);
    }

    @Transactional
    public Plan removeItem(long studentId, long itemId) {
        requireOwnerOrAdvisor(studentId);
        jdbc.sql("DELETE FROM academic_plan_item WHERE id = ? AND student_id = ?").params(itemId, studentId).update();
        touch(studentId);
        return plan(studentId);
    }

    /** PLN-03: any change after review puts the plan back to draft. */
    private void touch(long studentId) {
        jdbc.sql("""
                INSERT INTO academic_plan (student_id, status) VALUES (?, 'DRAFT')
                ON CONFLICT (student_id) DO UPDATE SET status = 'DRAFT', updated_at = now()""").param(studentId).update();
    }

    @Transactional
    public Plan submit(long studentId) {
        if (studentId != access.me()) throw new com.campuscore.common.ForbiddenException("Only the student can submit their plan");
        Plan p = plan(studentId);
        if (p.terms().isEmpty()) throw new BusinessRuleException("PLN-03", "Add at least one course before submitting");
        jdbc.sql("""
                INSERT INTO academic_plan (student_id, status) VALUES (?, 'SUBMITTED')
                ON CONFLICT (student_id) DO UPDATE SET status = 'SUBMITTED', comment = NULL, updated_at = now()""").param(studentId).update();
        Long advisor = jdbc.sql("SELECT advisor_id FROM student WHERE id = ?").param(studentId).query(Long.class).optional().orElse(null);
        if (advisor != null) {
            notifications.notify(advisor, "ADVISING", "Plan submitted for review", "A student submitted their academic plan.", "/advising/" + studentId);
        }
        return plan(studentId);
    }

    /** PLN-03: the advisor approves or returns the plan with a comment. */
    @Transactional
    public Plan review(long studentId, boolean approve, String comment) {
        access.requireAdvise(studentId);
        String status = jdbc.sql("SELECT status FROM academic_plan WHERE student_id = ?").param(studentId).query(String.class).optional().orElse("DRAFT");
        if (!"SUBMITTED".equals(status)) throw new BusinessRuleException("PLN-03", "Only a submitted plan can be reviewed");
        if (!approve && (comment == null || comment.isBlank())) throw new BusinessRuleException("PLN-03", "Say what to change when returning a plan");
        jdbc.sql("UPDATE academic_plan SET status = ?, comment = ?, reviewed_by = ?, reviewed_at = now() WHERE student_id = ?")
                .params(approve ? "APPROVED" : "RETURNED", comment, currentUser.id(), studentId).update();
        notifications.notify(access.userIdOf(studentId), "ADVISING", approve ? "Your plan was approved" : "Your plan needs changes",
                comment == null ? "" : comment, "/plan");
        return plan(studentId);
    }

    private void requireOwnerOrAdvisor(long studentId) {
        if (currentUser.isStudent()) {
            if (access.me() != studentId) throw new com.campuscore.common.ForbiddenException("You can only change your own plan");
        } else {
            access.requireAdvise(studentId);
        }
    }
}

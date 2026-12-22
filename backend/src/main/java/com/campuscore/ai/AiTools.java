package com.campuscore.ai;

import com.anthropic.core.JsonValue;
import com.anthropic.models.beta.messages.BetaTool;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.degree.DegreeAudit;
import com.campuscore.degree.DegreeService;
import com.campuscore.schedule.ScheduleBuilder;
import com.campuscore.schedule.ScheduleService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * AI-05: tools the assistant may call. All of them only read data. The two "suggest_*" tools do not change
 * anything either: they put a button in the chat that the user presses (or ignores); the normal API then
 * applies every business rule when the button is pressed.
 */
@Component
public class AiTools {
    /** A change the user can confirm with one click. */
    public record Suggestion(String kind, String label, String reason, Long termId, Long courseId, List<Long> sectionIds) {}
    public record Outcome(String text, boolean error, List<Suggestion> suggestions) {
        static Outcome ok(String text) { return new Outcome(text, false, List.of()); }
        static Outcome fail(String text) { return new Outcome(text, true, List.of()); }
    }
    /** Who is asking; tools never act for anyone else. */
    public record Caller(long userId, String role, Long studentId) {
        boolean student() { return studentId != null; }
    }

    private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("\\b([A-Za-z]{2,4})\\s?(\\d{3})\\b");

    private final JdbcClient jdbc;
    private final ScheduleService schedules;
    private final DegreeService degrees;
    private final Clock clock;

    public AiTools(JdbcClient jdbc, ScheduleService schedules, DegreeService degrees, Clock clock) {
        this.jdbc = jdbc;
        this.schedules = schedules;
        this.degrees = degrees;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ definitions

    public List<BetaTool> definitions(Caller caller) {
        List<BetaTool> tools = new ArrayList<>();
        tools.add(tool("search_catalog",
                "Search the course catalogue by code, title or topic. Returns matching courses with units, prerequisites "
                        + "and the sections offered in the next term open for enrollment (days, times, instructor, seats left).",
                Map.of("query", Map.of("type", "string", "description", "Words to look for, e.g. 'statistics' or 'CS301'"),
                        "term_code", Map.of("type", "string", "description", "Optional term code such as 2027SP")),
                List.of("query")));
        if (caller.student()) {
            tools.add(tool("build_timetable",
                    "Build conflict-free timetables for a set of courses in a term, keeping the student's current classes. "
                            + "Returns the best options ranked by fewest days on campus and fewest gaps, with section ids.",
                    Map.of("course_codes", Map.of("type", "array", "items", Map.of("type", "string"), "description", "Course codes, e.g. [\"CS301\", \"MATH201\"]"),
                            "term_code", Map.of("type", "string", "description", "Optional term code; defaults to the next term open for enrollment")),
                    List.of("course_codes")));
            tools.add(tool("degree_progress",
                    "The student's degree audit: each requirement group, which courses are done, in progress, planned or missing, "
                            + "units earned and graduation eligibility. Use it to draft a study plan.",
                    Map.of(), List.of()));
            tools.add(tool("suggest_enrollment",
                    "Offer the student a button to enroll in these sections (for example one timetable option). Nothing happens "
                            + "until the student presses it, and enrollment rules are checked then.",
                    Map.of("section_ids", Map.of("type", "array", "items", Map.of("type", "integer")),
                            "reason", Map.of("type", "string", "description", "One short sentence shown with the button")),
                    List.of("section_ids", "reason")));
            tools.add(tool("suggest_plan_addition",
                    "Offer the student a button to add a course to their multi-term academic plan for a given term.",
                    Map.of("course_code", Map.of("type", "string"), "term_code", Map.of("type", "string"),
                            "reason", Map.of("type", "string", "description", "One short sentence shown with the button")),
                    List.of("course_code", "term_code", "reason")));
        }
        return tools;
    }

    private static BetaTool tool(String name, String description, Map<String, Object> properties, List<String> required) {
        BetaTool.InputSchema.Properties.Builder props = BetaTool.InputSchema.Properties.builder();
        properties.forEach((k, v) -> props.putAdditionalProperty(k, JsonValue.from(v)));
        return BetaTool.builder().name(name).description(description)
                .inputSchema(BetaTool.InputSchema.builder().properties(props.build()).required(required).build())
                .build();
    }

    // ------------------------------------------------------------------ execution

    public Outcome run(Caller caller, String name, Map<?, ?> input) {
        try {
            return switch (name) {
                case "search_catalog" -> searchCatalog(str(input, "query"), str(input, "term_code"));
                case "build_timetable" -> student(caller) ? timetable(caller, codes(input.get("course_codes")), str(input, "term_code")) : notForYou();
                case "degree_progress" -> student(caller) ? degreeProgress(caller) : notForYou();
                case "suggest_enrollment" -> student(caller) ? suggestEnrollment(caller, ids(input.get("section_ids")), str(input, "reason")) : notForYou();
                case "suggest_plan_addition" -> student(caller) ? suggestPlan(str(input, "course_code"), str(input, "term_code"), str(input, "reason")) : notForYou();
                default -> Outcome.fail("Unknown tool " + name);
            };
        } catch (BusinessRuleException e) {
            return Outcome.fail(e.getMessage());
        } catch (RuntimeException e) {
            return Outcome.fail("The tool failed: " + e.getMessage());
        }
    }

    Outcome searchCatalog(String query, String termCode) {
        if (query == null || query.isBlank()) return Outcome.fail("Give a search query");
        Optional<Term> term = term(termCode);
        String like = "%" + query.trim().toLowerCase().replace(" ", "%") + "%";
        record C(long id, String code, String title, int units, String department, String prereqs) {}
        List<C> courses = jdbc.sql("""
                SELECT c.id, c.code, c.title, c.units, c.department,
                       (SELECT string_agg(p.code || ' (min ' || cp.min_grade || ')', ', ') FROM course_prerequisite cp
                        JOIN course p ON p.id = cp.prerequisite_id WHERE cp.course_id = c.id) AS prereqs
                FROM course c WHERE c.active AND (lower(c.code) LIKE :q OR lower(replace(c.code, ' ', '')) LIKE :q
                      OR lower(c.title) LIKE :q OR lower(COALESCE(c.description, '')) LIKE :q OR lower(c.department) LIKE :q)
                ORDER BY c.code LIMIT 8""").param("q", like).query(C.class).list();
        if (courses.isEmpty()) return Outcome.ok("No courses match \"" + query + "\".");
        StringBuilder sb = new StringBuilder();
        term.ifPresent(t -> sb.append("Sections shown for ").append(t.name()).append(" (").append(t.code()).append(")\n"));
        for (C c : courses) {
            sb.append("- ").append(c.code()).append(" ").append(c.title()).append(", ").append(c.units()).append(" units, ")
                    .append(c.department()).append(c.prereqs() == null ? "" : "; prerequisites: " + c.prereqs()).append('\n');
            term.ifPresent(t -> jdbc.sql("""
                    SELECT cs.id, cs.section_code, COALESCE(cs.meeting_days, 'TBA') AS days, cs.start_time, cs.end_time,
                           COALESCE(u.full_name, 'TBA') AS instructor, v.capacity - v.enrolled_count AS seats, v.waitlisted_count
                    FROM class_section cs JOIN v_section_enrollment v ON v.section_id = cs.id LEFT JOIN app_user u ON u.id = cs.instructor_id
                    WHERE cs.course_id = ? AND cs.term_id = ? AND cs.status = 'OPEN' ORDER BY cs.section_code""")
                    .params(c.id(), t.id())
                    .query((rs, i) -> "    section " + rs.getString(2) + " (id " + rs.getLong(1) + "): " + rs.getString(3) + " "
                            + rs.getTime(4) + "–" + rs.getTime(5) + ", " + rs.getString(6) + ", "
                            + (rs.getInt(7) > 0 ? rs.getInt(7) + " seats left" : "full, " + rs.getInt(8) + " waitlisted"))
                    .list().forEach(l -> sb.append(l).append('\n')));
        }
        return Outcome.ok(sb.toString());
    }

    Outcome timetable(Caller caller, List<String> courseCodes, String termCode) {
        Term term = term(termCode).orElse(null);
        if (term == null) return Outcome.fail("No term is open for enrollment");
        List<Long> ids = courseIds(courseCodes);
        if (ids.size() != courseCodes.size()) return Outcome.fail("Unknown course code among " + courseCodes);
        ScheduleBuilder.Result r = schedules.build(caller.studentId(), term.id(), ids, 3, false, true);
        if (!r.unavailableCourses().isEmpty()) return Outcome.ok("No open sections with room in " + term.code() + " for: " + r.unavailableCourses());
        if (r.options().isEmpty()) return Outcome.ok("Every combination clashes with another class or with the student's current classes.");
        StringBuilder sb = new StringBuilder("Timetables for " + term.name() + " (" + term.code() + "), best first:\n");
        int n = 1;
        for (ScheduleBuilder.Option o : r.options()) {
            sb.append("Option ").append(n++).append(" — ").append(o.daysOnCampus()).append(" days on campus, ")
                    .append(o.gapMinutes()).append(" min of gaps").append(o.anyWaitlist() ? ", includes a waitlist" : "").append(":\n");
            for (ScheduleBuilder.Slot s : o.sections()) {
                sb.append("  ").append(s.courseCode()).append("-").append(s.sectionCode()).append(" (section id ").append(s.sectionId())
                        .append(") ").append(s.days()).append(" ").append(s.start()).append("–").append(s.end())
                        .append(s.waitlistOnly() ? " [waitlist only]" : "").append('\n');
            }
        }
        return Outcome.ok(sb.toString());
    }

    Outcome degreeProgress(Caller caller) {
        DegreeAudit.Result a = degrees.audit(caller.studentId());
        StringBuilder sb = new StringBuilder(a.programName() + ": " + a.unitsEarned() + " of " + a.requiredUnits() + " units earned ("
                + a.percentComplete() + "%), " + a.unitsInProgress() + " in progress, " + a.unitsPlanned() + " planned. GPA "
                + (a.gpa() == null ? "n/a" : a.gpa()) + " (minimum " + a.minGpa() + "). "
                + (a.eligibleToGraduate() ? "Eligible to graduate." : "Not yet eligible to graduate.") + "\n");
        for (DegreeAudit.RequirementResult r : a.requirements()) {
            sb.append("- ").append(r.name()).append(" [").append(r.outcome()).append("]")
                    .append(r.minCourses() == null ? "" : ", needs " + r.minCourses() + " course(s)")
                    .append(" with ").append(r.minGrade()).append(" or better: ");
            sb.append(r.courses().stream().map(c -> c.code() + " " + c.progress() + (c.grade() == null ? "" : " " + c.grade()))
                    .collect(Collectors.joining(", "))).append('\n');
        }
        var terms = degrees.planTerms();
        if (!terms.isEmpty()) {
            sb.append("Terms you can plan: ").append(terms.stream().map(t -> t.name() + " (" + t.code() + ")")
                    .collect(Collectors.joining(", "))).append('\n');
        }
        return Outcome.ok(sb.toString());
    }

    Outcome suggestEnrollment(Caller caller, List<Long> sectionIds, String reason) {
        if (sectionIds.isEmpty()) return Outcome.fail("No sections given");
        record S(long id, String label, long termId) {}
        List<S> rows = jdbc.sql("""
                SELECT cs.id, c.code || '-' || cs.section_code AS label, cs.term_id FROM class_section cs JOIN course c ON c.id = cs.course_id
                JOIN term t ON t.id = cs.term_id WHERE cs.id IN (:ids) AND cs.status = 'OPEN' AND t.enrollment_close >= :today""")
                .param("ids", sectionIds).param("today", LocalDate.now(clock)).query(S.class).list();
        if (rows.size() != sectionIds.size()) return Outcome.fail("Some sections do not exist or are not open for enrollment");
        String label = "Enroll in " + rows.stream().map(S::label).collect(Collectors.joining(", "));
        return new Outcome("Shown to the student as a button: \"" + label + "\". They decide whether to press it.", false,
                List.of(new Suggestion("ENROLL", label, reason, rows.get(0).termId(), null, rows.stream().map(S::id).toList())));
    }

    Outcome suggestPlan(String courseCode, String termCode, String reason) {
        List<Long> ids = courseIds(List.of(courseCode == null ? "" : courseCode));
        if (ids.isEmpty()) return Outcome.fail("Unknown course " + courseCode);
        Term term = jdbc.sql("SELECT id, code, name FROM term WHERE upper(code) = upper(?) AND end_date >= ?")
                .params(termCode == null ? "" : termCode, LocalDate.now(clock)).query(Term.class).optional().orElse(null);
        if (term == null) return Outcome.fail("Term " + termCode + " is not a current or future term");
        String code = jdbc.sql("SELECT code FROM course WHERE id = ?").param(ids.get(0)).query(String.class).single();
        String label = "Add " + code + " to my plan for " + term.code();
        return new Outcome("Shown to the student as a button: \"" + label + "\".", false,
                List.of(new Suggestion("ADD_TO_PLAN", label, reason, term.id(), ids.get(0), List.of())));
    }

    // ------------------------------------------------------------------ helpers

    record Term(long id, String code, String name) {}

    /** The named term, or the next one still open for enrollment. */
    Optional<Term> term(String code) {
        if (code != null && !code.isBlank()) {
            return jdbc.sql("SELECT id, code, name FROM term WHERE upper(code) = upper(?)").param(code.trim()).query(Term.class).optional();
        }
        return jdbc.sql("SELECT id, code, name FROM term WHERE enrollment_close >= ? ORDER BY start_date LIMIT 1")
                .param(LocalDate.now(clock)).query(Term.class).optional();
    }

    List<Long> courseIds(List<String> codes) {
        List<String> norm = codes.stream().map(c -> c.replace(" ", "").toUpperCase()).toList();
        if (norm.isEmpty()) return List.of();
        return jdbc.sql("SELECT id FROM course WHERE replace(upper(code), ' ', '') IN (:codes)").param("codes", norm).query(Long.class).list();
    }

    /** Course codes mentioned in free text, e.g. "cs 301 and MATH201". */
    static List<String> codesIn(String text) {
        Set<String> out = new LinkedHashSet<>();
        var m = CODE.matcher(text);
        while (m.find()) out.add(m.group(1).toUpperCase() + m.group(2));
        return new ArrayList<>(out);
    }

    private static boolean student(Caller c) { return c.student(); }

    private static Outcome notForYou() { return Outcome.fail("This tool is only available to students"); }

    private static String str(Map<?, ?> in, String key) {
        Object v = in.get(key);
        return v == null ? null : v.toString();
    }

    private static List<String> codes(Object v) {
        if (v instanceof Collection<?> c) return c.stream().map(Object::toString).toList();
        return v == null ? List.of() : codesIn(v.toString());
    }

    private static List<Long> ids(Object v) {
        if (!(v instanceof Collection<?> c)) return List.of();
        List<Long> out = new ArrayList<>();
        for (Object o : c) {
            try { out.add(Long.valueOf(o.toString().replaceAll("\\.0$", ""))); } catch (NumberFormatException ignored) { }
        }
        return out;
    }
}

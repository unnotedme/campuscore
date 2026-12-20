package com.campuscore.degree;

import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.degree.DegreeAudit.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DegreeAuditTest {
    static final Map<String, BigDecimal> POINTS = Map.of("A", new BigDecimal("4.0"), "B", new BigDecimal("3.0"),
            "C", new BigDecimal("2.0"), "D", new BigDecimal("1.0"), "F", BigDecimal.ZERO, "W", BigDecimal.ZERO);
    static final Set<String> NON_GPA = Set.of("W", "I");

    static Requirement chooseTwo(String minGrade) {
        return new Requirement(1, "Core", null, 2, null, minGrade, List.of(
                new CourseRef(10, "CS101", "Intro", 4), new CourseRef(11, "CS201", "Data structures", 4),
                new CourseRef(12, "CS301", "Algorithms", 4)));
    }

    static Taken done(long id, String grade) { return new Taken(id, "X", 4, Progress.DONE, grade, "2026FA"); }

    @Test
    @DisplayName("AUD-02: two passing courses of three satisfy 'choose 2'")
    void chooseNComplete() {
        var r = DegreeAudit.evaluate(chooseTwo("C"), Map.of(10L, done(10, "A"), 12L, done(12, "C")), POINTS, NON_GPA);
        assertThat(r.outcome()).isEqualTo(Outcome.COMPLETE);
        assertThat(r.coursesDone()).isEqualTo(2);
        assertThat(r.unitsDone()).isEqualTo(8);
    }

    @Test
    @DisplayName("AUD-02: a grade under the minimum, an F or a W does not count")
    void belowMinimum() {
        var r = DegreeAudit.evaluate(chooseTwo("C"), Map.of(10L, done(10, "D"), 11L, done(11, "W"), 12L, done(12, "B")), POINTS, NON_GPA);
        assertThat(r.outcome()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(r.courses().get(0).note()).contains("below the required C");
        assertThat(r.courses().get(1).progress()).isEqualTo(Progress.MISSING);
    }

    @Test
    @DisplayName("AUD-03: in-progress and planned courses give their own outcome")
    void inProgressAndPlanned() {
        var ip = DegreeAudit.evaluate(chooseTwo("D"), Map.of(10L, done(10, "A"),
                11L, new Taken(11, "CS201", 4, Progress.IN_PROGRESS, null, "2027SP")), POINTS, NON_GPA);
        assertThat(ip.outcome()).isEqualTo(Outcome.IN_PROGRESS);
        var planned = DegreeAudit.evaluate(chooseTwo("D"), Map.of(10L, done(10, "A"),
                12L, new Taken(12, "CS301", 4, Progress.PLANNED, null, "2027FA")), POINTS, NON_GPA);
        assertThat(planned.outcome()).isEqualTo(Outcome.PLANNED);
    }

    @Test
    @DisplayName("AUD-01: a unit-based rule counts units, not courses")
    void unitRule() {
        Requirement electives = new Requirement(2, "Electives", null, null, 8, "D", chooseTwo("D").courses());
        assertThat(DegreeAudit.evaluate(electives, Map.of(10L, done(10, "B")), POINTS, NON_GPA).outcome()).isEqualTo(Outcome.INCOMPLETE);
        assertThat(DegreeAudit.evaluate(electives, Map.of(10L, done(10, "B"), 11L, done(11, "C")), POINTS, NON_GPA).outcome())
                .isEqualTo(Outcome.COMPLETE);
    }

    @Test
    @DisplayName("AUD-03: graduation needs every group, the units and the GPA")
    void eligibility() {
        var complete = DegreeAudit.evaluate(chooseTwo("C"), Map.of(10L, done(10, "A"), 11L, done(11, "A")), POINTS, NON_GPA);
        assertThat(DegreeAudit.eligible(List.of(complete), 120, 120, true)).isTrue();
        assertThat(DegreeAudit.eligible(List.of(complete), 116, 120, true)).isFalse();
        assertThat(DegreeAudit.eligible(List.of(complete), 120, 120, false)).isFalse();
        assertThat(DegreeAudit.percent(60, 120)).isEqualTo(50);
        assertThat(DegreeAudit.percent(130, 120)).isEqualTo(100);
    }
}

package com.campuscore.grades;

import static com.campuscore.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.catalog.Term;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.student.Student;
import com.campuscore.student.StudentStatus;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** GRD-03: GPA = Σ(points × units) / Σ(units), only grades that count in GPA. */
class GpaCalculationTest {
    final Term term = pastTerm();
    final Student s = student(StudentStatus.ACTIVE);

    private Enrollment graded(int units, String grade) {
        return completed(s, section(course("C" + units + grade, units), term, null, null, null, 10), grade);
    }

    @Test
    void weightsByUnits() {
        // A in a 4-unit course and C in a 2-unit course: (16 + 4) / 6 = 3.33
        assertThat(GradeService.gpa(List.of(graded(4, "A"), graded(2, "C")), gradeScale()))
                .isEqualByComparingTo(new BigDecimal("3.33"));
    }

    @Test
    void failingGradesCountWithdrawalsDoNot() {
        Enrollment w = graded(4, "W");
        // D (1.0 × 4) + F (0 × 4) = 4 / 8 = 0.50; W is ignored.
        assertThat(GradeService.gpa(List.of(graded(4, "D"), graded(4, "F"), w), gradeScale()))
                .isEqualByComparingTo(new BigDecimal("0.50"));
    }

    @Test
    void noGpaWithoutGpaBearingGrades() {
        assertThat(GradeService.gpa(List.of(graded(3, "W"), graded(3, "I")), gradeScale())).isNull();
        assertThat(GradeService.gpa(List.of(), gradeScale())).isNull();
    }

    @Test
    void meetsComparesPointsAndRequiresPassing() {
        var scale = gradeScale();
        assertThat(scale.get("B").meets(scale.get("C"))).isTrue();
        assertThat(scale.get("C").meets(scale.get("C"))).isTrue();
        assertThat(scale.get("C-").meets(scale.get("C"))).isFalse();
        assertThat(scale.get("F").meets(scale.get("F"))).isFalse();
    }
}

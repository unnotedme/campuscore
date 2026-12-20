package com.campuscore.teaching;

import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.teaching.Gradebook.Category;
import com.campuscore.teaching.Gradebook.Item;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GradebookTest {
    static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    @DisplayName("GBK-02: weighted average of category percentages")
    void weighted() {
        var cats = List.of(new Category(1L, "Homework", d("40")), new Category(2L, "Exams", d("60")));
        var items = List.of(new Item(1, 1L, d("50"), d("45"), true), new Item(2, 1L, d("50"), d("35"), true),   // 80%
                new Item(3, 2L, d("100"), d("90"), true));                                                    // 90%
        var r = Gradebook.compute(cats, items);
        assertThat(r.percent()).isEqualByComparingTo("86.00");   // 0.4·80 + 0.6·90
        assertThat(r.suggestedGrade()).isEqualTo("B");
    }

    @Test
    @DisplayName("GBK-02: an empty category is left out and the rest are re-scaled")
    void rescale() {
        var cats = List.of(new Category(1L, "Homework", d("40")), new Category(2L, "Exams", d("60")));
        var r = Gradebook.compute(cats, List.of(new Item(1, 1L, d("10"), d("9.5"), true), new Item(2, 2L, d("100"), null, false)));
        assertThat(r.percent()).isEqualByComparingTo("95.00");
        assertThat(r.suggestedGrade()).isEqualTo("A");
    }

    @Test
    @DisplayName("GBK-02: an overdue item with no submission counts as zero; future items do not count")
    void overdueCountsAsZero() {
        var r = Gradebook.compute(List.of(), List.of(new Item(1, null, d("20"), d("20"), true), new Item(2, null, d("20"), null, true),
                new Item(3, null, d("20"), null, false)));
        assertThat(r.percent()).isEqualByComparingTo("50.00");
        assertThat(r.suggestedGrade()).isEqualTo("F");
    }

    @Test
    @DisplayName("GBK-02: uncategorised work gets the weight the categories leave over")
    void otherCategory() {
        var r = Gradebook.compute(List.of(new Category(1L, "Exams", d("75"))),
                List.of(new Item(1, 1L, d("100"), d("100"), true), new Item(2, null, d("10"), d("6"), true)));
        assertThat(r.categories()).extracting(Gradebook.CategoryScore::name).containsExactly("Exams", "Other");
        assertThat(r.percent()).isEqualByComparingTo("90.00");   // 0.75·100 + 0.25·60
    }

    @Test
    @DisplayName("GBK-03: letter cut-offs")
    void letters() {
        assertThat(Gradebook.letter(d("93"))).isEqualTo("A");
        assertThat(Gradebook.letter(d("92.99"))).isEqualTo("A-");
        assertThat(Gradebook.letter(d("70"))).isEqualTo("C-");
        assertThat(Gradebook.letter(d("59.9"))).isEqualTo("F");
        assertThat(Gradebook.compute(List.of(), List.of()).percent()).isNull();
    }
}

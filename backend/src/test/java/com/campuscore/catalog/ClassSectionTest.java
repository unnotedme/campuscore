package com.campuscore.catalog;

import static com.campuscore.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ClassSectionTest {

    @ParameterizedTest(name = "{0} {1}-{2} vs {3} {4}-{5} -> {6}")
    @CsvSource({
            "MW,  09:00, 10:30, W,   10:00, 11:00, true",    // overlap on Wednesday
            "MW,  09:00, 10:30, TR,  09:00, 10:30, false",   // no shared day
            "MW,  09:00, 10:30, MW,  10:30, 11:30, false",   // back to back
            "MWF, 11:00, 11:50, F,   09:00, 12:00, true",    // contained
            "TR,  18:00, 19:30, R,   17:00, 18:01, true"})   // one-minute overlap, R = Thursday
    void overlaps(String d1, String s1, String e1, String d2, String s2, String e2, boolean expected) {
        Term t = openTerm();
        ClassSection a = section(course("A", 3), t, d1, s1, e1, 10);
        ClassSection b = section(course("B", 3), t, d2, s2, e2, 10);
        assertThat(a.overlaps(b)).isEqualTo(expected);
        assertThat(b.overlaps(a)).isEqualTo(expected);
    }

    @org.junit.jupiter.api.Test
    void sectionsWithoutAScheduleNeverConflict() {
        Term t = openTerm();
        ClassSection online = section(course("A", 3), t, null, null, null, 10);
        assertThat(online.overlaps(section(course("B", 3), t, "MTWRF", "00:00", "23:59", 10))).isFalse();
    }
}

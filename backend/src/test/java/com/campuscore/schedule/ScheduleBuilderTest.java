package com.campuscore.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.schedule.ScheduleBuilder.Slot;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScheduleBuilderTest {
    static Slot s(long id, long course, String days, String start, String end) {
        return new Slot(id, course, "C" + course, "0" + id, days, LocalTime.parse(start), LocalTime.parse(end), null, null, 10, false);
    }

    @Test
    @DisplayName("SCH-01: clashing combinations are dropped")
    void dropsClashes() {
        Map<Long, List<Slot>> in = new LinkedHashMap<>();
        in.put(1L, List.of(s(1, 1, "MW", "09:00", "10:30"), s(2, 1, "TR", "09:00", "10:30")));
        in.put(2L, List.of(s(3, 2, "MW", "10:00", "11:00")));
        var r = ScheduleBuilder.build(in, List.of(), 10, false);
        assertThat(r.options()).hasSize(1);
        assertThat(r.options().get(0).sections()).extracting(Slot::sectionId).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    @DisplayName("SCH-02: fewer days on campus ranks first, then fewer gaps")
    void ranking() {
        Map<Long, List<Slot>> in = new LinkedHashMap<>();
        in.put(1L, List.of(s(1, 1, "MW", "09:00", "10:00"), s(2, 1, "TR", "09:00", "10:00")));
        in.put(2L, List.of(s(3, 2, "MW", "13:00", "14:00"), s(4, 2, "MW", "10:00", "11:00")));
        var best = ScheduleBuilder.build(in, List.of(), 10, false).options().get(0);
        assertThat(best.daysOnCampus()).isEqualTo(2);
        assertThat(best.gapMinutes()).isZero();
        assertThat(best.sections()).extracting(Slot::sectionId).containsExactlyInAnyOrder(1L, 4L);
    }

    @Test
    @DisplayName("SCH-01: current classes are kept and respected; back-to-back is not a clash")
    void keepsFixed() {
        Map<Long, List<Slot>> in = Map.of(1L, List.of(s(1, 1, "F", "09:00", "12:00"), s(2, 1, "F", "12:00", "13:00")));
        var r = ScheduleBuilder.build(in, List.of(s(9, 9, "F", "08:00", "10:00")), 10, false);
        assertThat(r.options()).hasSize(1);
        assertThat(r.options().get(0).sections()).extracting(Slot::sectionId).containsExactly(2L);
    }

    @Test
    @DisplayName("SCH-02: a course with nothing usable is named")
    void unavailable() {
        Slot full = new Slot(1, 1, "CS201", "01", "MW", LocalTime.of(9, 0), LocalTime.of(10, 0), null, null, 0, true);
        var r = ScheduleBuilder.build(Map.of(1L, List.of(full)), List.of(), 10, true);
        assertThat(r.options()).isEmpty();
        assertThat(r.unavailableCourses()).containsExactly("CS201");
    }
}

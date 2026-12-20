package com.campuscore.schedule;

import java.time.LocalTime;
import java.util.*;

/**
 * SCH-01/02: finds every combination of one section per chosen course with no time clashes, also avoiding
 * classes the student already has, then ranks them (fewer days on campus, then fewer gaps, then later starts).
 * Pure logic, unit-tested without a database.
 */
public final class ScheduleBuilder {
    private ScheduleBuilder() {}

    public record Slot(long sectionId, long courseId, String courseCode, String sectionCode, String days,
                       LocalTime start, LocalTime end, String instructor, String room, int seatsLeft, boolean waitlistOnly) {}
    public record Option(List<Slot> sections, int daysOnCampus, int gapMinutes, LocalTime earliestStart, boolean anyWaitlist) {}
    public record Result(List<Option> options, int combinationsChecked, List<String> unavailableCourses) {}

    public static Result build(Map<Long, List<Slot>> sectionsByCourse, List<Slot> fixed, int limit, boolean avoidWaitlist) {
        List<String> unavailable = new ArrayList<>();
        List<List<Slot>> choices = new ArrayList<>();
        for (var e : sectionsByCourse.entrySet()) {
            List<Slot> usable = e.getValue().stream().filter(s -> !avoidWaitlist || !s.waitlistOnly()).toList();
            if (usable.isEmpty()) {
                unavailable.add(e.getValue().isEmpty() ? "course " + e.getKey() : e.getValue().get(0).courseCode());
            } else {
                choices.add(usable);
            }
        }
        if (!unavailable.isEmpty()) return new Result(List.of(), 0, unavailable);
        choices.sort(Comparator.comparingInt(List::size));          // most constrained course first
        List<Option> found = new ArrayList<>();
        int[] checked = {0};
        search(choices, 0, new ArrayList<>(fixed), fixed.size(), found, checked, 5000);
        found.sort(Comparator.comparingInt(Option::daysOnCampus).thenComparingInt(Option::gapMinutes)
                .thenComparing(Option::anyWaitlist).thenComparing(Option::earliestStart, Comparator.reverseOrder()));
        return new Result(found.subList(0, Math.min(limit, found.size())), checked[0], List.of());
    }

    private static void search(List<List<Slot>> choices, int i, List<Slot> picked, int fixedCount, List<Option> out,
                               int[] checked, int cap) {
        if (out.size() >= cap) return;
        if (i == choices.size()) {
            out.add(score(picked, fixedCount));
            return;
        }
        for (Slot s : choices.get(i)) {
            checked[0]++;
            if (picked.stream().anyMatch(p -> clash(p, s))) continue;
            picked.add(s);
            search(choices, i + 1, picked, fixedCount, out, checked, cap);
            picked.remove(picked.size() - 1);
        }
    }

    public static boolean clash(Slot a, Slot b) {
        if (a.days() == null || b.days() == null || a.start() == null || b.start() == null) return false;
        boolean sharedDay = a.days().chars().anyMatch(d -> b.days().indexOf(d) >= 0);
        return sharedDay && a.start().isBefore(b.end()) && b.start().isBefore(a.end());
    }

    static Option score(List<Slot> all, int fixedCount) {
        Set<Character> days = new HashSet<>();
        Map<Character, List<Slot>> byDay = new HashMap<>();
        for (Slot s : all) {
            if (s.days() == null || s.start() == null) continue;
            for (char d : s.days().toCharArray()) {
                days.add(d);
                byDay.computeIfAbsent(d, k -> new ArrayList<>()).add(s);
            }
        }
        int gaps = 0;
        for (List<Slot> day : byDay.values()) {
            day.sort(Comparator.comparing(Slot::start));
            for (int k = 1; k < day.size(); k++) {
                gaps += (int) java.time.Duration.between(day.get(k - 1).end(), day.get(k).start()).toMinutes();
            }
        }
        List<Slot> chosen = List.copyOf(all.subList(fixedCount, all.size()));
        LocalTime earliest = all.stream().map(Slot::start).filter(Objects::nonNull).min(LocalTime::compareTo).orElse(LocalTime.NOON);
        return new Option(chosen, days.size(), gaps, earliest, chosen.stream().anyMatch(Slot::waitlistOnly));
    }
}

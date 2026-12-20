package com.campuscore.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import com.campuscore.calendar.CalendarService.CalendarItem;
import com.campuscore.calendar.CalendarService.Kind;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ICalFeedTest {
    @Test
    @DisplayName("CAL-03: RFC 5545 escaping, CRLF endings, 75-octet folding and alarms for deadlines")
    void render() {
        String title = "CS201-01: Lab; part 1, with a very long title that certainly goes beyond seventy-five octets of text";
        var item = new CalendarItem("a1", title, Instant.parse("2027-01-10T09:00:00Z"), null, Kind.DEADLINE, 4L, "Line 1\nLine 2", null);
        String ics = ICalFeed.render(List.of(item), "Ana", Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("DTSTART:20270110T090000Z", "\\;", "\\,", "DESCRIPTION:Line 1\\nLine 2", "TRIGGER:-PT24H");
        for (String line : ics.split("\r\n")) assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        assertThat(ics).contains("\r\n ");   // folded continuation line
    }
}

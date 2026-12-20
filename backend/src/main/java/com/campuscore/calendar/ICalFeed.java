package com.campuscore.calendar;

import com.campuscore.calendar.CalendarService.CalendarItem;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

/**
 * CAL-03: a private iCalendar (RFC 5545) feed, so classes, deadlines and exams show up in Google Calendar,
 * Outlook or Apple Calendar. The URL carries a random token instead of a password; it can be regenerated.
 */
@RestController
@RequestMapping("/api/calendar")
public class ICalFeed {
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private final CalendarService calendar;
    private final JdbcClient jdbc;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final String apiUrl;

    public ICalFeed(CalendarService calendar, JdbcClient jdbc, CurrentUser currentUser, Clock clock,
                    @Value("${campuscore.api-url:http://localhost:8080}") String apiUrl) {
        this.calendar = calendar;
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.clock = clock;
        this.apiUrl = apiUrl;
    }

    @GetMapping("/feed-url")
    public Map<String, String> feedUrl() {
        UUID token = jdbc.sql("SELECT calendar_token FROM app_user WHERE id = ?").param(currentUser.id()).query(UUID.class).single();
        return Map.of("url", apiUrl + "/api/calendar/feed/" + token + ".ics");
    }

    /** Anyone who had the old link loses access. */
    @PostMapping("/feed-url/regenerate")
    public Map<String, String> regenerate() {
        jdbc.sql("UPDATE app_user SET calendar_token = gen_random_uuid() WHERE id = ?").param(currentUser.id()).update();
        return feedUrl();
    }

    @GetMapping(value = "/feed/{token}.ics")
    public ResponseEntity<String> feed(@PathVariable String token) {
        UUID t;
        try { t = UUID.fromString(token); } catch (IllegalArgumentException e) { throw new NotFoundException("Calendar feed", "?"); }
        record U(long id, String role, String fullName) {}
        U user = jdbc.sql("SELECT id, role, full_name FROM app_user WHERE calendar_token = ?").param(t).query(U.class)
                .optional().orElseThrow(() -> new NotFoundException("Calendar feed", "?"));
        Instant now = clock.instant();
        List<CalendarItem> items = calendar.itemsFor(user.id(), "STUDENT".equals(user.role()), "PROFESSOR".equals(user.role()),
                now.minus(Duration.ofDays(14)), now.plus(Duration.ofDays(90)));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/calendar; charset=utf-8"))
                .header("Content-Disposition", "inline; filename=campuscore.ics")
                .body(render(items, user.fullName(), now));
    }

    static String render(List<CalendarItem> items, String owner, Instant now) {
        StringBuilder sb = new StringBuilder();
        line(sb, "BEGIN:VCALENDAR");
        line(sb, "VERSION:2.0");
        line(sb, "PRODID:-//CampusCore//Student Information System//EN");
        line(sb, "CALSCALE:GREGORIAN");
        line(sb, "X-WR-CALNAME:" + escape("CampusCore – " + owner));
        line(sb, "REFRESH-INTERVAL;VALUE=DURATION:PT1H");
        for (CalendarItem i : items) {
            line(sb, "BEGIN:VEVENT");
            line(sb, "UID:" + i.id() + "-" + i.start().getEpochSecond() + "@campuscore");
            line(sb, "DTSTAMP:" + UTC.format(now));
            line(sb, "DTSTART:" + UTC.format(i.start()));
            line(sb, "DTEND:" + UTC.format(i.end() != null ? i.end() : i.start().plus(Duration.ofMinutes(i.kind() == CalendarService.Kind.TERM ? 0 : 30))));
            line(sb, "SUMMARY:" + escape(i.title()));
            if (i.detail() != null) line(sb, "DESCRIPTION:" + escape(i.detail()));
            line(sb, "CATEGORIES:" + i.kind());
            if (i.kind() == CalendarService.Kind.DEADLINE || i.kind() == CalendarService.Kind.EXAM) {
                line(sb, "BEGIN:VALARM");
                line(sb, "ACTION:DISPLAY");
                line(sb, "DESCRIPTION:" + escape(i.title()));
                line(sb, "TRIGGER:-PT24H");
                line(sb, "END:VALARM");
            }
            line(sb, "END:VEVENT");
        }
        line(sb, "END:VCALENDAR");
        return sb.toString();
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }

    /** RFC 5545 §3.1: CRLF line ends, lines folded at 75 octets. */
    private static void line(StringBuilder sb, String content) {
        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= 75) { sb.append(content).append("\r\n"); return; }
        int count = 0;
        StringBuilder cur = new StringBuilder();
        for (int cp : content.codePoints().toArray()) {
            int len = new String(Character.toChars(cp)).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (count + len > 74) { sb.append(cur).append("\r\n "); cur.setLength(0); count = 1; }
            cur.appendCodePoint(cp);
            count += len;
        }
        sb.append(cur).append("\r\n");
    }
}

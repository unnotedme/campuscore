package com.campuscore.notification;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** NTF-04: per-user, per-type choice of in-app and email delivery. Missing rows mean the defaults. */
@Component
public class NotificationPreferences {
    public record Preference(String type, String label, boolean inApp, boolean email) {}
    public record Channels(boolean inApp, boolean email) {}

    /** Every type the system sends, with a label for the settings screen and its default email choice. */
    public static final Map<String, Object[]> TYPES = new LinkedHashMap<>();
    static {
        TYPES.put("DEADLINE_REMINDER", new Object[]{"Upcoming deadlines and tests", true});
        TYPES.put("NEW_ASSIGNMENT", new Object[]{"New assignments and tests", false});
        TYPES.put("SCORE_POSTED", new Object[]{"Scores and feedback", false});
        TYPES.put("GRADE_POSTED", new Object[]{"Final grades", true});
        TYPES.put("ANNOUNCEMENT", new Object[]{"Class announcements", false});
        TYPES.put("NEW_MESSAGE", new Object[]{"Chat messages", false});
        TYPES.put("ENROLLED", new Object[]{"Enrollment confirmations", false});
        TYPES.put("WAITLISTED", new Object[]{"Waitlist updates", false});
        TYPES.put("PROMOTED", new Object[]{"Seat from the waitlist", true});
        TYPES.put("DROPPED", new Object[]{"Dropped classes", true});
        TYPES.put("STATUS_CHANGED", new Object[]{"Student status changes", true});
        TYPES.put("HOLD", new Object[]{"Holds on your record", true});
        TYPES.put("OVERRIDE", new Object[]{"Permission requests", false});
        TYPES.put("ADVISING", new Object[]{"Advising and plan reviews", false});
        TYPES.put("GRADE_CHANGE", new Object[]{"Grade change requests", false});
    }

    private final JdbcClient jdbc;

    public NotificationPreferences(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Channels channels(long userId, String type) {
        boolean defaultEmail = TYPES.containsKey(type) && (Boolean) TYPES.get(type)[1];
        return jdbc.sql("SELECT in_app, email FROM notification_preference WHERE user_id = ? AND type = ?")
                .params(userId, type).query((rs, i) -> new Channels(rs.getBoolean(1), rs.getBoolean(2)))
                .optional().orElse(new Channels(true, defaultEmail));
    }

    public List<Preference> all(long userId) {
        Map<String, Channels> saved = new HashMap<>();
        jdbc.sql("SELECT type, in_app, email FROM notification_preference WHERE user_id = ?").param(userId)
                .query((rs, i) -> saved.put(rs.getString(1), new Channels(rs.getBoolean(2), rs.getBoolean(3)))).list();
        List<Preference> out = new ArrayList<>();
        TYPES.forEach((type, meta) -> {
            Channels c = saved.getOrDefault(type, new Channels(true, (Boolean) meta[1]));
            out.add(new Preference(type, (String) meta[0], c.inApp(), c.email()));
        });
        return out;
    }

    @Transactional
    public List<Preference> save(long userId, List<Preference> prefs) {
        for (Preference p : prefs) {
            if (!TYPES.containsKey(p.type())) throw new IllegalArgumentException("Unknown notification type " + p.type());
            jdbc.sql("""
                    INSERT INTO notification_preference (user_id, type, in_app, email) VALUES (?, ?, ?, ?)
                    ON CONFLICT (user_id, type) DO UPDATE SET in_app = EXCLUDED.in_app, email = EXCLUDED.email""")
                    .params(userId, p.type(), p.inApp(), p.email()).update();
        }
        return all(userId);
    }
}

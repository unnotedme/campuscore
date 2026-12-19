package com.campuscore.notification;

import com.campuscore.coursework.ReminderQueries;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** NTF-02: remind students about unsubmitted work that is due soon. Idempotent via dedupe keys. */
@Component
public class DeadlineReminderJob {
    private static final Logger log = LoggerFactory.getLogger(DeadlineReminderJob.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM HH:mm");

    private final ReminderQueries queries;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final Clock clock;

    public DeadlineReminderJob(ReminderQueries queries, NotificationService notifications,
                               SettingsService settings, Clock clock) {
        this.queries = queries;
        this.notifications = notifications;
        this.settings = settings;
        this.clock = clock;
    }

    @Scheduled(cron = "${campuscore.reminders.cron}")
    public int run() {
        Instant now = clock.instant();
        Instant horizon = now.plus(Duration.ofHours(settings.getInt(SettingKey.REMINDER_HOURS_BEFORE)));
        int sent = 0;
        for (var due : queries.unsubmittedDueBetween(now, horizon)) {
            String when = WHEN.format(due.dueAt().atZone(ZoneId.systemDefault()));
            boolean created = notifications.notifyOnce(due.userId(), "DEADLINE_REMINDER",
                    "Due soon: " + due.title(), due.sectionLabel() + " — due " + when + " and not submitted yet.",
                    "/classes/" + due.sectionId(), "reminder:" + due.assignmentId() + ":" + due.studentId());
            if (created) sent++;
        }
        if (sent > 0) log.info("Sent {} deadline reminders", sent);
        return sent;
    }
}

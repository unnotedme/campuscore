package com.campuscore.notification;

import com.campuscore.common.NotFoundException;
import com.campuscore.common.ForbiddenException;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NTF-01: in-app notifications. */
@Service
public class NotificationService {
    private final NotificationRepository repository;
    private final Clock clock;
    private final NotificationPreferences preferences;
    private final MailGateway mail;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final org.springframework.jdbc.core.simple.JdbcClient jdbc;
    private final String appUrl;

    public NotificationService(NotificationRepository repository, Clock clock, NotificationPreferences preferences,
                               MailGateway mail, org.springframework.context.ApplicationEventPublisher events,
                               org.springframework.jdbc.core.simple.JdbcClient jdbc,
                               @org.springframework.beans.factory.annotation.Value("${campuscore.app-url:http://localhost:5173}") String appUrl) {
        this.repository = repository;
        this.clock = clock;
        this.preferences = preferences;
        this.mail = mail;
        this.events = events;
        this.jdbc = jdbc;
        this.appUrl = appUrl;
    }

    /** NTF-01, NTF-04: stored in-app and/or emailed according to the user's preferences, and pushed live. */
    @Transactional
    public void notify(long userId, String type, String title, String body, String link) {
        NotificationPreferences.Channels c = preferences.channels(userId, type);
        if (c.inApp()) repository.save(new Notification(userId, type, title, body, link, null, clock.instant()));
        deliver(userId, type, title, body, link, c);
    }

    /** Returns true if a new notification was created (false if one with this key already exists). */
    @Transactional
    public boolean notifyOnce(long userId, String type, String title, String body, String link, String dedupeKey) {
        NotificationPreferences.Channels c = preferences.channels(userId, type);
        // the dedupe row is kept even when in-app is off, so email is not repeated either
        boolean created = repository.insertOnce(userId, type, title, body, link, dedupeKey, clock.instant()) > 0;
        if (created && !c.inApp()) repository.hideByKey(dedupeKey, clock.instant());
        if (created) deliver(userId, type, title, body, link, c);
        return created;
    }

    private void deliver(long userId, String type, String title, String body, String link, NotificationPreferences.Channels c) {
        if (c.inApp()) {
            events.publishEvent(new com.campuscore.live.LiveEvent(userId, java.util.Map.of(
                    "type", "notification", "kind", type, "title", title, "link", link == null ? "" : link)));
        }
        if (c.email()) {
            String to = jdbc.sql("SELECT email FROM app_user WHERE id = ?").param(userId).query(String.class).optional().orElse(null);
            if (to != null) {
                String text = (body == null ? "" : body + "\n\n") + (link == null ? "" : appUrl + link + "\n\n")
                        + "You can change which emails you get under Notifications → Preferences.";
                events.publishEvent(new EmailRequested(to, "[CampusCore] " + title, text));
            }
        }
    }

    /** Sent after commit so a rolled-back change never emails anyone. */
    public record EmailRequested(String to, String subject, String body) {}

    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    public void sendEmail(EmailRequested e) {
        mail.send(e.to(), e.subject(), e.body());
    }

    @Transactional(readOnly = true)
    public List<Notification> recent(long userId) {
        return repository.findTop50ByUserIdAndHiddenFalseOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return repository.countByUserIdAndReadAtIsNullAndHiddenFalse(userId);
    }

    @Transactional
    public void markRead(long userId, long notificationId) {
        Notification n = repository.findById(notificationId)
                .orElseThrow(() -> new NotFoundException("Notification", notificationId));
        if (!n.getUserId().equals(userId)) throw new ForbiddenException("Not your notification");
        if (n.getReadAt() == null) n.setReadAt(clock.instant());
    }

    @Transactional
    public void markAllRead(long userId) {
        repository.markAllRead(userId, clock.instant());
    }
}

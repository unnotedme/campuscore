package com.campuscore.notification;

import com.campuscore.common.CurrentUser;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;
    private final CurrentUser currentUser;
    private final NotificationPreferences preferences;
    private final MailGateway mail;

    public NotificationController(NotificationService notifications, CurrentUser currentUser,
                                  NotificationPreferences preferences, MailGateway mail) {
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.preferences = preferences;
        this.mail = mail;
    }

    @GetMapping("/preferences")
    public List<NotificationPreferences.Preference> preferences() {
        return preferences.all(currentUser.id());
    }

    @PutMapping("/preferences")
    public List<NotificationPreferences.Preference> savePreferences(@RequestBody List<NotificationPreferences.Preference> prefs) {
        return preferences.save(currentUser.id(), prefs);
    }

    /** Development aid: the last emails the system tried to send (shown to the registrar only). */
    @GetMapping("/outbox")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public List<MailGateway.OutboxMessage> outbox() {
        return mail.outbox();
    }

    @GetMapping
    public List<Notification> recent() {
        return notifications.recent(currentUser.id());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() {
        return Map.of("count", notifications.unreadCount(currentUser.id()));
    }

    @PostMapping("/{id}/read")
    public void markRead(@PathVariable long id) {
        notifications.markRead(currentUser.id(), id);
    }

    @PostMapping("/read-all")
    public void markAllRead() {
        notifications.markAllRead(currentUser.id());
    }
}

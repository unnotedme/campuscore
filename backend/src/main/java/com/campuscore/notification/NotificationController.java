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

    public NotificationController(NotificationService notifications, CurrentUser currentUser) {
        this.notifications = notifications;
        this.currentUser = currentUser;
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

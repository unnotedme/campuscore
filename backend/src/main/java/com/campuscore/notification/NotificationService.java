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

    public NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void notify(long userId, String type, String title, String body, String link) {
        repository.save(new Notification(userId, type, title, body, link, null, clock.instant()));
    }

    /** Returns true if a new notification was created (false if one with this key already exists). */
    @Transactional
    public boolean notifyOnce(long userId, String type, String title, String body, String link, String dedupeKey) {
        return repository.insertOnce(userId, type, title, body, link, dedupeKey, clock.instant()) > 0;
    }

    @Transactional(readOnly = true)
    public List<Notification> recent(long userId) {
        return repository.findTop50ByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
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

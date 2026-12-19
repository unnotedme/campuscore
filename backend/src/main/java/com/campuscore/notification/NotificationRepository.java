package com.campuscore.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
    long countByUserIdAndReadAtIsNull(Long userId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
    int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

    /** NTF-02: insert-if-absent keyed on dedupe_key, so a reminder is only ever sent once. */
    @Modifying
    @Query(value = """
            INSERT INTO notification (user_id, type, title, body, link, dedupe_key, created_at)
            VALUES (:userId, :type, :title, :body, :link, :dedupeKey, :now)
            ON CONFLICT (dedupe_key) DO NOTHING""", nativeQuery = true)
    int insertOnce(@Param("userId") Long userId, @Param("type") String type, @Param("title") String title,
                   @Param("body") String body, @Param("link") String link, @Param("dedupeKey") String dedupeKey,
                   @Param("now") Instant now);
}

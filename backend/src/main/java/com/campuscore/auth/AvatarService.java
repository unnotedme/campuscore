package com.campuscore.auth;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import com.campuscore.storage.FileStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * PRF-01: a PNG, JPEG or WebP picture up to 2 MB. The type is read from the file's first bytes, not trusted
 * from the upload. PRF-02: uploading again replaces it. PRF-03: removing it brings the initials back.
 */
@Service
public class AvatarService {
    static final int MAX_BYTES = 2 * 1024 * 1024;

    public record Avatar(String contentType, byte[] data, Instant updatedAt) {}

    private final org.springframework.jdbc.core.simple.JdbcClient jdbc;
    private final FileStorage storage;
    private final Clock clock;

    public AvatarService(org.springframework.jdbc.core.simple.JdbcClient jdbc, FileStorage storage, Clock clock) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional
    public void save(long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BusinessRuleException("PRF-01", "Choose a picture to upload");
        if (file.getSize() > MAX_BYTES) throw new BusinessRuleException("PRF-01", "The picture must be 2 MB or smaller");
        byte[] data;
        try { data = file.getBytes(); } catch (IOException e) { throw new UncheckedIOException(e); }
        String type = sniff(data).orElseThrow(() -> new BusinessRuleException("PRF-01", "Use a PNG, JPEG or WebP picture"));
        String oldKey = storageKey(userId);
        String key = storage.external() ? "avatars/" + userId + "/" + java.util.UUID.randomUUID() : null;
        if (key != null) storage.put(key, data, type);
        jdbc.sql("""
                INSERT INTO user_avatar (user_id, content_type, size_bytes, data, storage_key, updated_at)
                VALUES (:id, :type, :size, :data, :key, :at)
                ON CONFLICT (user_id) DO UPDATE SET content_type = EXCLUDED.content_type, size_bytes = EXCLUDED.size_bytes,
                    data = EXCLUDED.data, storage_key = EXCLUDED.storage_key, updated_at = EXCLUDED.updated_at""")
                .param("id", userId).param("type", type).param("size", data.length)
                .param("data", key == null ? data : null).param("key", key).param("at", java.sql.Timestamp.from(clock.instant()))
                .update();
        if (oldKey != null) storage.delete(oldKey);
    }

    @Transactional
    public void remove(long userId) {
        String key = storageKey(userId);
        jdbc.sql("DELETE FROM user_avatar WHERE user_id = ?").param(userId).update();
        if (key != null) storage.delete(key);
    }

    @Transactional(readOnly = true)
    public Avatar get(long userId) {
        record Row(String contentType, byte[] data, String storageKey, java.sql.Timestamp updatedAt) {}
        Row r = jdbc.sql("SELECT content_type, data, storage_key, updated_at FROM user_avatar WHERE user_id = ?")
                .param(userId).query(Row.class).optional().orElseThrow(() -> new NotFoundException("Profile picture for user", userId));
        return new Avatar(r.contentType(), r.data() != null ? r.data() : storage.get(r.storageKey()), r.updatedAt().toInstant());
    }

    /** When the picture last changed, or null when there is none: the client uses it to know when to fetch again. */
    Instant updatedAt(long userId) {
        return jdbc.sql("SELECT updated_at FROM user_avatar WHERE user_id = ?").param(userId)
                .query(java.sql.Timestamp.class).optional().map(java.sql.Timestamp::toInstant).orElse(null);
    }

    private String storageKey(long userId) {
        return jdbc.sql("SELECT storage_key FROM user_avatar WHERE user_id = ?").param(userId)
                .query(String.class).optional().orElse(null);
    }

    static Optional<String> sniff(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return Optional.of("image/png");
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) return Optional.of("image/jpeg");
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return Optional.of("image/webp");
        return Optional.empty();
    }
}

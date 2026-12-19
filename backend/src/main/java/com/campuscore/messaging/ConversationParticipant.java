package com.campuscore.messaging;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;

@Entity
@Table(name = "conversation_participant")
@IdClass(ConversationParticipant.Key.class)
public class ConversationParticipant {
    public record Key(Long conversationId, Long userId) implements Serializable {
        public Key() { this(null, null); }
    }

    @Id
    @Column(name = "conversation_id")
    private Long conversationId;
    @Id
    @Column(name = "user_id")
    private Long userId;
    @Column(name = "last_read_at")
    private Instant lastReadAt;

    protected ConversationParticipant() {}

    public ConversationParticipant(Long conversationId, Long userId, Instant lastReadAt) {
        this.conversationId = conversationId;
        this.userId = userId;
        this.lastReadAt = lastReadAt;
    }

    public Long getConversationId() { return conversationId; }
    public Long getUserId() { return userId; }
    public Instant getLastReadAt() { return lastReadAt; }
    public void setLastReadAt(Instant lastReadAt) { this.lastReadAt = lastReadAt; }
}

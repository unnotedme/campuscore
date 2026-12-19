package com.campuscore.messaging;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class MessagingDtos {
    private MessagingDtos() {}

    public record Participant(Long userId, String name, String role) {}

    public record ConversationDto(Long id, String subject, Long sectionId, List<Participant> participants,
                                  String lastMessage, Instant updatedAt, long unread) {}

    public record MessageDto(Long id, Long senderId, String senderName, String body, Instant sentAt, boolean mine) {}

    public record StartConversation(@NotNull Long recipientUserId, @NotBlank @Size(max = 150) String subject,
                                    Long sectionId, @NotBlank @Size(max = 5000) String body) {}

    public record SendMessage(@NotBlank @Size(max = 5000) String body) {}

    public record Contact(Long userId, String name, String role, String context, Long sectionId) {}
}

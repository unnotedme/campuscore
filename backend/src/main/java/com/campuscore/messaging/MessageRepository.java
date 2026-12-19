package com.campuscore.messaging;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<Message, Long> {
    long countByConversationIdAndSenderIdNot(Long conversationId, Long senderId);

    List<Message> findByConversationIdOrderBySentAtAsc(Long conversationId);
    Optional<Message> findFirstByConversationIdOrderBySentAtDesc(Long conversationId);

    @Query("""
            select count(m) from Message m
            where m.conversationId = :conversationId and m.senderId <> :userId
              and m.sentAt > :since""")
    long countUnread(@Param("conversationId") Long conversationId, @Param("userId") Long userId,
                     @Param("since") Instant since);
}

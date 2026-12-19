package com.campuscore.messaging;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    @Query("""
            select c from Conversation c
            where exists (select 1 from ConversationParticipant p where p.conversationId = c.id and p.userId = :userId)
            order by c.updatedAt desc""")
    List<Conversation> findForUser(@Param("userId") Long userId);
}

package com.campuscore.ai;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;

public interface AiChatMessageRepository extends JpaRepository<AiChatMessage, Long> {
    List<AiChatMessage> findTop30ByUserIdOrderByCreatedAtDesc(Long userId);

    @Modifying
    void deleteByUserId(Long userId);
}

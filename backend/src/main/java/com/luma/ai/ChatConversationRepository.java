package com.luma.ai;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ChatConversationRepository extends EntityStore<ChatConversation> {
    Optional<ChatConversation> findByIdAndUserId(UUID id, UUID userId);
    Slice<ChatConversation> findByUserIdOrderByCreatedAtDescIdAsc(UUID userId, Pageable page);
}

package com.luma.ai;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ChatMessageRepository extends EntityStore<ChatMessage> {
    Slice<ChatMessage> findByConversationIdAndConversationUserIdOrderByOrdinalAsc(
            UUID conversationId, UUID userId, Pageable page);
}

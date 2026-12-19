package com.luma.ai;

import com.luma.common.EntityStore;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;

public interface ConversationDocumentRepository extends EntityStore<ConversationDocument> {
    @EntityGraph(attributePaths = "document")
    Slice<ConversationDocument> findByConversationIdAndUserIdOrderByDocumentIdAsc(
            UUID conversationId, UUID userId, Pageable page);
}

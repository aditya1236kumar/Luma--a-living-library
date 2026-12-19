package com.luma.documents;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface DocumentChunkRepository extends EntityStore<DocumentChunk> {
    Optional<DocumentChunk> findByIdAndDocumentUserId(UUID id, UUID userId);
    Slice<DocumentChunk> findByDocumentIdAndDocumentUserIdOrderByOrdinalAsc(
            UUID documentId, UUID userId, Pageable page);
}

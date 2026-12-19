package com.luma.documents;

import com.luma.common.EntityStore;
import java.util.Optional;
import java.util.UUID;

public interface ChunkEmbeddingRepository extends EntityStore<ChunkEmbedding> {
    Optional<ChunkEmbedding> findByChunkIdAndModelIdAndChunkDocumentUserId(
            UUID chunkId, UUID modelId, UUID userId);
}

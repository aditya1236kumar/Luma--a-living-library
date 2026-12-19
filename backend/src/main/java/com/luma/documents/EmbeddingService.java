package com.luma.documents;

import java.util.NoSuchElementException;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@EnableConfigurationProperties(EmbeddingSettings.class)
public class EmbeddingService {
    private final EmbeddingSettings settings;
    private final EmbeddingModelRepository models;
    private final DocumentChunkRepository chunks;
    private final ChunkEmbeddingRepository embeddings;

    public EmbeddingService(EmbeddingSettings settings, EmbeddingModelRepository models,
                            DocumentChunkRepository chunks, ChunkEmbeddingRepository embeddings) {
        this.settings = settings;
        this.models = models;
        this.chunks = chunks;
        this.embeddings = embeddings;
    }

    // The caller computes the vector outside this short database transaction.
    @Transactional
    public void store(UUID ownerId, UUID chunkId, float[] vector) {
        if (!settings.enabled()) {
            throw new IllegalStateException("Embeddings are disabled");
        }
        if (vector == null || vector.length != settings.dimensions()) {
            throw new IllegalArgumentException("Unexpected embedding dimensions");
        }
        DocumentChunk chunk = chunks.findByIdAndDocumentUserId(chunkId, ownerId)
                .orElseThrow(() -> new NoSuchElementException("Chunk not found"));
        EmbeddingModel model = models.findByModelKey(settings.model()).orElseGet(() -> {
            models.register(settings.model(), settings.dimensions());
            return models.findByModelKey(settings.model()).orElseThrow();
        });
        if (model.getDimensions() != settings.dimensions()) {
            throw new IllegalStateException("Dimensions changed for an existing embedding model");
        }
        embeddings.save(new ChunkEmbedding(chunk, model, vector));
    }
}

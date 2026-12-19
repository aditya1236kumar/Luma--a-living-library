package com.luma.documents;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "chunk_embeddings")
public class ChunkEmbedding extends AuditedEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "chunk_id", nullable = false, updatable = false)
    private DocumentChunk chunk;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "model_id", nullable = false, updatable = false)
    private EmbeddingModel model;

    @JdbcTypeCode(SqlTypes.VECTOR)
    @Column(name = "embedding", nullable = false, columnDefinition = "vector")
    private float[] embedding;

    protected ChunkEmbedding() {}

    public ChunkEmbedding(DocumentChunk chunk, EmbeddingModel model, float[] embedding) {
        this.chunk = chunk;
        this.model = model;
        this.embedding = embedding.clone();
    }

    public DocumentChunk getChunk() {
        return chunk;
    }

    public EmbeddingModel getModel() {
        return model;
    }

    public float[] getEmbedding() {
        return embedding.clone();
    }

}

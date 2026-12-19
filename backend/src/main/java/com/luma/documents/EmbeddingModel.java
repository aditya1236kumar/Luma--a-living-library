package com.luma.documents;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "embedding_models")
public class EmbeddingModel extends AuditedEntity {
    @Column(name = "model_key", nullable = false, length = 200)
    private String modelKey;

    @Column(name = "dimensions", nullable = false)
    private int dimensions;

    protected EmbeddingModel() {}

    public EmbeddingModel(String modelKey, int dimensions) {
        this.modelKey = modelKey;
        this.dimensions = dimensions;
    }

    public String getModelKey() {
        return modelKey;
    }

    public int getDimensions() {
        return dimensions;
    }

}

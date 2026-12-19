package com.luma.documents;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("luma.embedding")
public record EmbeddingSettings(String model, int dimensions) {
    public EmbeddingSettings {
        model = model == null ? "" : model.strip();
        if (model.isEmpty() != (dimensions == 0) || model.length() > 200
                || dimensions < 0 || dimensions > 16000) {
            throw new IllegalArgumentException("Configure a versioned model key and 1 to 16000 dimensions together");
        }
    }

    public boolean enabled() {
        return !model.isEmpty();
    }
}

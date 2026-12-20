package com.luma.ai;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("luma.research")
record ResearchSettings(boolean enabled, String chatUrl, String chatModel, String chatKey,
        String embeddingUrl, String embeddingModel, String embeddingKey, int topK, double minScore,
        int contextChars, int maxTokens, int dailyQuestions, int dailyChunks, int timeoutSeconds) {
    ResearchSettings {
        if (enabled) {
            validate(chatUrl, chatModel, chatKey);
            validate(embeddingUrl, embeddingModel, embeddingKey);
            if (topK < 1 || topK > 12 || !Double.isFinite(minScore) || minScore < 0 || minScore > 1
                    || contextChars < 500 || contextChars > 32000 || maxTokens < 16 || maxTokens > 4096
                    || dailyQuestions < 1 || dailyChunks < 1 || timeoutSeconds < 5 || timeoutSeconds > 300) {
                throw new IllegalArgumentException("Invalid AI usage or retrieval settings");
            }
        }
    }

    private static void validate(String url, String model, String key) {
        URI uri = URI.create(url);
        String host = uri.getHost();
        boolean local = "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
        if (host == null || uri.getUserInfo()!=null || uri.getQuery()!=null || uri.getFragment()!=null
                || model.isBlank() || (!local && key.isBlank())
                || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("Configure a model with an authenticated HTTPS or loopback endpoint");
        }
    }

    @Override public String toString() { return "ResearchSettings[enabled=" + enabled + "]"; }
}

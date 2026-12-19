package com.luma.documents;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("luma.documents")
record DocumentSettings(int maxBytes, int chunkSize, int overlap, Path directory,
                        String bucket, String region, String endpoint, boolean pathStyle) {
    DocumentSettings {
        if (maxBytes < 1 || maxBytes > 10485760 || chunkSize < 64 || chunkSize > 16000
                || overlap < 0 || overlap >= chunkSize || directory == null || !directory.isAbsolute()) {
            throw new IllegalArgumentException("Invalid document limits or storage path");
        }
    }
}

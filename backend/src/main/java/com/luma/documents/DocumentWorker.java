package com.luma.documents;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="luma.documents.worker", matchIfMissing=true)
class DocumentWorker {
    private final DocumentPipeline pipeline;

    DocumentWorker(DocumentPipeline pipeline) { this.pipeline = pipeline; }

    @Scheduled(fixedDelay=1500)
    void run() {
        pipeline.cleanup();
        pipeline.processNext();
    }
}

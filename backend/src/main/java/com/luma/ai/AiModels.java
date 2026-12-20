package com.luma.ai;

import com.luma.documents.EmbeddingSettings;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(ResearchSettings.class)
class AiModels {
    private final EmbeddingModel embeddings;
    private final ChatModel chat;
    private final Duration deadline;
    private final int dimensions;

    AiModels(ResearchSettings config, EmbeddingSettings vector) {
        dimensions = vector.dimensions();
        deadline = Duration.ofSeconds(config.timeoutSeconds());
        if (!config.enabled()) {
            embeddings = null;
            chat = null;
            return;
        }
        if (!vector.enabled()) throw new IllegalArgumentException("Set the embedding model key and dimensions");
        var embeddingOptions = OpenAiEmbeddingOptions.builder()
                .baseUrl(config.embeddingUrl()).apiKey(key(config.embeddingKey()))
                .timeout(deadline).maxRetries(0).model(config.embeddingModel())
                .encodingFormat(OpenAiEmbeddingOptions.EncodingFormat.FLOAT).build();
        embeddings = OpenAiEmbeddingModel.builder().options(embeddingOptions).build();
        var chatOptions = OpenAiChatOptions.builder()
                .baseUrl(config.chatUrl()).apiKey(key(config.chatKey())).model(config.chatModel())
                .timeout(deadline).maxRetries(0).temperature(0.0).maxTokens(config.maxTokens())
                .streamUsage(true).build();
        chat = OpenAiChatModel.builder().options(chatOptions).build();
    }

    // The SDK requires a nonempty bearer value even for unauthenticated loopback servers.
    private String key(String configured) {
        return configured.isBlank() ? UUID.randomUUID().toString() : configured;
    }

    record Vector(float[] values, Integer tokens) {}
    record Tokens(Integer input, Integer output) {}

    Vector embed(String text) {
        var response = embeddings.embedForResponse(List.of(text));
        float[] values = response.getResult().getOutput();
        double norm=0;
        for (float value:values) norm += (double)value*value;
        if (values.length!=dimensions || !Double.isFinite(norm) || norm==0) {
            throw new IllegalStateException("Invalid embedding shape");
        }
        return new Vector(values,response.getMetadata().getUsage().getPromptTokens());
    }

    Tokens generate(String system, String request, Consumer<String> sink) {
        var prompt = new Prompt(List.of(new SystemMessage(system), new UserMessage(request)));
        Integer input = null, output = null;
        long start = System.nanoTime();
        try (var stream = chat.stream(prompt).timeout(deadline).toStream(1)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                if (System.nanoTime()-start>deadline.toNanos()) throw new IllegalStateException("Generation timeout");
                var next = iterator.next();
                var usage = next.getMetadata().getUsage();
                if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens()>0) {
                    input=usage.getPromptTokens();
                    output=usage.getCompletionTokens();
                }
                if (next.getResult()!=null && next.getResult().getOutput().getText()!=null) {
                    sink.accept(next.getResult().getOutput().getText());
                }
            }
        }
        return new Tokens(input,output);
    }
}

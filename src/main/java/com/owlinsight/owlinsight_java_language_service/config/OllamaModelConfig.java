package com.owlinsight.owlinsight_java_language_service.config;

import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Models served by Ollama: the default, for local development. */
@Configuration
@ConditionalOnProperty(name = "ai.provider", havingValue = "ollama", matchIfMissing = true)
public class OllamaModelConfig {
    @Bean
    public EmbeddingModel embeddingModel(@Value("${ollama.base-url}") String baseUrl,
                                         @Value("${embedding-model.model-name}") String modelName) {
        return OllamaEmbeddingModel.builder()
                .baseUrl(baseUrl)
                .modelName(modelName)
                .build();
    }

    @Bean
    public ChatModel chatModel(@Value("${ollama.base-url}") String baseUrl,
                               @Value("${chat-model.model-name}") String modelName,
                               @Value("${chat-model.temperature}") double temperature,
                               @Value("${chat-model.timeout-seconds}") long timeoutSeconds,
                               @Value("${chat-model.context-window}") int contextWindow,
                               @Value("${chat-model.log-requests}") boolean logRequests) {
        return OllamaChatModel.builder()
                .baseUrl(baseUrl)
                .modelName(modelName)
                .temperature(temperature)
                .numCtx(contextWindow)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .think(false) // reasoning traces add latency and are not needed for structured output
                .supportedCapabilities(Capability.RESPONSE_FORMAT_JSON_SCHEMA)
                .logRequests(logRequests)
                .logResponses(logRequests)
                .build();
    }
}

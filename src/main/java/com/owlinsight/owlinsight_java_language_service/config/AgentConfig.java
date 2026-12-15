package com.owlinsight.owlinsight_java_language_service.config;

import com.owlinsight.owlinsight_java_language_service.domain.models.ModelVersion;
import com.owlinsight.owlinsight_java_language_service.infrastructure.llm.JavaSyntaxAssistant;
import com.owlinsight.owlinsight_java_language_service.infrastructure.llm.PromptFingerprint;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import dev.langchain4j.service.AiServices;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Ollama models: the same configuration as the English service. */
@Configuration
public class AgentConfig {
    @Value("${ollama.base-url:http://localhost:11434}")
    private String baseUrl;

    @Value("${embedding-model.model-name}")
    private String embeddingModel;

    @Value("${chat-model.model-name:qwen3.5:latest}")
    private String chatModelName;

    @Value("${chat-model.temperature:0.1}")
    private double chatTemperature;

    @Value("${chat-model.timeout-seconds:180}")
    private long chatTimeoutSeconds;

    @Value("${chat-model.context-window:16384}")
    private int chatContextWindow;

    @Value("${chat-model.log-requests:false}")
    private boolean logChatRequests;

    @Bean
    public EmbeddingModel embeddingModel() {
        return OllamaEmbeddingModel.builder()
                .baseUrl(baseUrl)
                .modelName(embeddingModel)
                .build();
    }

    @Bean
    public ChatModel chatModel() {
        return OllamaChatModel.builder()
                .baseUrl(baseUrl)
                .modelName(chatModelName)
                .temperature(chatTemperature)
                .numCtx(chatContextWindow)
                .timeout(Duration.ofSeconds(chatTimeoutSeconds))
                .think(false) // reasoning traces add latency and are not needed for structured output
                .supportedCapabilities(Capability.RESPONSE_FORMAT_JSON_SCHEMA)
                .logRequests(logChatRequests)
                .logResponses(logChatRequests)
                .build();
    }

    @Bean
    public JavaSyntaxAssistant javaSyntaxAssistant(ChatModel chatModel) {
        return AiServices.create(JavaSyntaxAssistant.class, chatModel);
    }

    /** Recorded in the audit log with every analysis the model worked on. */
    @Bean
    public ModelVersion modelVersion() {
        return new ModelVersion(chatModelName, PromptFingerprint.of(JavaSyntaxAssistant.class));
    }
}

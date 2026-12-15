package com.owlinsight.owlinsight_java_language_service.config;

import com.owlinsight.owlinsight_java_language_service.domain.models.ModelVersion;
import com.owlinsight.owlinsight_java_language_service.infrastructure.llm.JavaSyntaxAssistant;
import com.owlinsight.owlinsight_java_language_service.infrastructure.llm.PromptFingerprint;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The assistant built on the configured chat model. {@code ai.provider} decides where the models run:
 * {@link OllamaModelConfig} (local development) or {@link BedrockModelConfig} (AWS).
 */
@Configuration
public class AgentConfig {
    @Bean
    public JavaSyntaxAssistant javaSyntaxAssistant(ChatModel chatModel) {
        return AiServices.create(JavaSyntaxAssistant.class, chatModel);
    }

    /** Recorded in the audit log with everything the model produced. */
    @Bean
    public ModelVersion modelVersion(@Value("${chat-model.model-name}") String chatModelName) {
        return new ModelVersion(chatModelName, PromptFingerprint.of(JavaSyntaxAssistant.class));
    }
}

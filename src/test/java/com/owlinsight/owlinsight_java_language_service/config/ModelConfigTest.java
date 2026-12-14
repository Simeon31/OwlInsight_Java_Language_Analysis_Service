package com.owlinsight.owlinsight_java_language_service.config;

import dev.langchain4j.model.bedrock.BedrockChatModel;
import dev.langchain4j.model.bedrock.BedrockTitanEmbeddingModel;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Loads the real application.yml and application-aws.yml. Creating the models does not call them. */
class ModelConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(OllamaModelConfig.class, BedrockModelConfig.class);

    @Test
    void usesOllamaByDefault() {
        runner.run(context -> {
            assertThat(context).getBean(ChatModel.class).isInstanceOf(OllamaChatModel.class);
            assertThat(context).getBean(EmbeddingModel.class).isInstanceOf(OllamaEmbeddingModel.class);
            assertThat(context).doesNotHaveBean(BedrockRuntimeClient.class);
        });
    }

    @Test
    void theAwsProfileUsesBedrockInStockholmWithMatchingVectorSettings() {
        runner.withPropertyValues("spring.profiles.active=aws").run(context -> {
            assertThat(context).getBean(ChatModel.class).isInstanceOfSatisfying(BedrockChatModel.class, model -> {
                assertThat(model.supportedCapabilities()).contains(Capability.RESPONSE_FORMAT_JSON_SCHEMA);
                assertThat(model.defaultRequestParameters().modelName()).startsWith("qwen.");
                assertThat(model.defaultRequestParameters().temperature()).isEqualTo(0.1);
            });
            assertThat(context).getBean(EmbeddingModel.class)
                    .isInstanceOfSatisfying(BedrockTitanEmbeddingModel.class,
                            model -> assertThat(model.dimension()).isEqualTo(1024));
            // Users' text must stay in the EU
            assertThat(context.getBean(BedrockRuntimeClient.class).serviceClientConfiguration().region())
                    .isEqualTo(Region.EU_NORTH_1);
            assertThat(context.getEnvironment().getProperty("mongodb.collection")).endsWith("titan_v2");
            assertThat(context.getEnvironment().getProperty("chat-model.log-requests")).isEqualTo("false");
        });
    }
}

package com.owlinsight.owlinsight_java_language_service.config;

import dev.langchain4j.model.bedrock.BedrockChatModel;
import dev.langchain4j.model.bedrock.BedrockTitanEmbeddingModel;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;

import java.time.Duration;

/**
 * Models served by Amazon Bedrock. Credentials come from the AWS default chain: the task's IAM role on ECS,
 * the local AWS profile elsewhere. Requests are never logged, because they contain the users' text.
 */
@Configuration
@ConditionalOnProperty(name = "ai.provider", havingValue = "bedrock")
public class BedrockModelConfig {
    /** The one client for both models, so that neither can fall back to LangChain4j's default region in the US. */
    @Bean
    public BedrockRuntimeClient bedrockRuntimeClient(@Value("${ai.bedrock.region}") String region,
                                                     @Value("${chat-model.timeout-seconds}") long timeoutSeconds) {
        Duration timeout = Duration.ofSeconds(timeoutSeconds);
        return BedrockRuntimeClient.builder()
                .region(Region.of(region))
                // The default read timeout of 30 seconds is shorter than many reviews take
                .httpClientBuilder(ApacheHttpClient.builder().socketTimeout(timeout))
                .overrideConfiguration(config -> config.apiCallTimeout(timeout))
                .build();
    }

    @Bean
    public EmbeddingModel embeddingModel(BedrockRuntimeClient client,
                                         @Value("${embedding-model.model-name}") String modelName,
                                         @Value("${mongodb.embedding-dimension}") int dimension) {
        return BedrockTitanEmbeddingModel.builder()
                .client(client)
                .model(modelName)
                .dimensions(dimension)
                .normalize(true)
                .build();
    }

    @Bean
    public ChatModel chatModel(BedrockRuntimeClient client,
                               @Value("${chat-model.model-name}") String modelName,
                               @Value("${chat-model.temperature}") double temperature) {
        return BedrockChatModel.builder()
                .client(client)
                .modelId(modelName)
                .defaultRequestParameters(ChatRequestParameters.builder().temperature(temperature).build())
                .supportedCapabilities(Capability.RESPONSE_FORMAT_JSON_SCHEMA)
                .maxRetries(0) // the AWS client already retries, within the timeout above
                .build();
    }
}

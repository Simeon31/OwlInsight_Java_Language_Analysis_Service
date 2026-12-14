package com.owlinsight.owlinsight_java_language_service.config;

import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.RagSourceProperties;
import com.mongodb.client.MongoClient;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.mongodb.IndexMapping;
import dev.langchain4j.store.embedding.mongodb.MongoDbEmbeddingStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashSet;

/** The Atlas vector store holding the Java documentation (a collection separate from the English service's). */
@Configuration
@EnableConfigurationProperties(RagSourceProperties.class)
public class RagConfig {
    @Value("${mongodb.database:java_analysis}")
    private String databaseName;

    @Value("${mongodb.collection:java_documents}")
    private String collectionName;

    @Value("${mongodb.vector-index:java_vector_index}")
    private String vectorIndexName;

    @Value("${mongodb.create-index:false}")
    private boolean createIndex;

    @Value("${mongodb.embedding-dimension:2560}")
    private int embeddingDimension;

    @Bean
    public EmbeddingStore<TextSegment> embeddingStore(MongoClient mongoClient) {
        return MongoDbEmbeddingStore.builder()
                .fromClient(mongoClient)
                .databaseName(databaseName)
                .collectionName(collectionName)
                .indexName(vectorIndexName)
                .createIndex(createIndex)
                .indexMapping(IndexMapping.builder()
                        .dimension(embeddingDimension)
                        .metadataFieldNames(new HashSet<>())
                        .build())
                .build();
    }
}

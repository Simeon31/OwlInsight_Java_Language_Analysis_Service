package com.owlinsight.owlinsight_java_language_service.infrastructure.rag;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Searches the ingested Java documentation. All queries of one call are embedded in a single batch.
 * Very short segments (a lone heading or code line) match almost anything, so segments shorter than
 * {@code rag.retrieval.min-excerpt-length} are skipped.
 */
@Component
public class JavaDocsRetriever {
    private static final int CANDIDATES_PER_RESULT = 4; // fetch extra so short segments can be filtered out

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> store;
    private final double minScore;
    private final int minExcerptLength;

    public JavaDocsRetriever(EmbeddingModel embeddingModel,
                             EmbeddingStore<TextSegment> store,
                             @Value("${rag.retrieval.min-score:0.75}") double minScore,
                             @Value("${rag.retrieval.min-excerpt-length:120}") int minExcerptLength) {
        this.embeddingModel = embeddingModel;
        this.store = store;
        this.minScore = minScore;
        this.minExcerptLength = minExcerptLength;
    }

    /** For each query, up to {@code maxResults} relevant excerpts, best first. */
    public List<List<Excerpt>> search(List<String> queries, int maxResults) {
        if (queries.isEmpty()) {
            return List.of();
        }
        List<Embedding> embeddings = embeddingModel.embedAll(queries.stream().map(TextSegment::from).toList()).content();
        return embeddings.stream()
                .map(embedding -> store.search(EmbeddingSearchRequest.builder()
                                .queryEmbedding(embedding)
                                .maxResults(maxResults * CANDIDATES_PER_RESULT)
                                .minScore(minScore)
                                .build())
                        .matches().stream()
                        .map(match -> toExcerpt(match.embedded(), match.score()))
                        .filter(excerpt -> excerpt.text().length() >= minExcerptLength)
                        .limit(maxResults)
                        .toList())
                .toList();
    }

    private static Excerpt toExcerpt(TextSegment segment, double score) {
        Metadata metadata = segment.metadata();
        return new Excerpt(segment.text().strip(), score,
                metadata.getString("source"), metadata.getString("title"), metadata.getString("url"));
    }

    public record Excerpt(String text, double score, String source, String title, String url) {
    }
}

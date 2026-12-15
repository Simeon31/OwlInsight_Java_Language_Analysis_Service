package com.owlinsight.owlinsight_java_language_service.infrastructure.rag;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.owlinsight.owlinsight_java_language_service.bll.interfaces.KnowledgeBase;
import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.HtmlSectionExtractor.Section;
import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.RagSourceProperties.Source;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Ingests the official Java documentation (JLS and dev.java tutorials) into the MongoDB Atlas vector
 * store, page by page and idempotently.
 *
 * <p>For every page a record in {@code rag_ingestions} stores the SHA-256 of its extracted text and the
 * number of segments stored. It is written only after all segments of the page are stored, so:
 * <ul>
 *   <li>page unchanged and complete: skipped;</li>
 *   <li>page changed, an earlier run crashed half-way, or segments exist without a record: that page's
 *       segments are deleted and it is ingested again, so the store never holds duplicates.</li>
 * </ul>
 * Downloaded pages are cached on disk ({@code rag.cache-dir}); delete the cache to pick up new versions.
 * Each segment starts with its section title and carries {@code source}, {@code title}, {@code url} and
 * {@code page} metadata, which become the references shown to the user.
 */
@Component
public class JavaDocsKnowledgeBase implements KnowledgeBase {
    private static final Logger log = LoggerFactory.getLogger(JavaDocsKnowledgeBase.class);
    private static final String INGESTIONS_COLLECTION = "rag_ingestions";
    private static final int EMBEDDING_BATCH_SIZE = 32;
    static final String PAGE_KEY = "page";

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> store;
    private final HtmlSectionExtractor extractor;
    private final RagSourceProperties properties;
    private final MongoClient mongoClient;
    private final Clock clock;
    private final String databaseName;
    private final String collectionName;
    private final Path cacheDir;
    private final DocumentSplitter splitter;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    public JavaDocsKnowledgeBase(EmbeddingModel embeddingModel,
                                 EmbeddingStore<TextSegment> store,
                                 HtmlSectionExtractor extractor,
                                 RagSourceProperties properties,
                                 MongoClient mongoClient,
                                 Clock clock,
                                 @Value("${mongodb.database:java_analysis}") String databaseName,
                                 @Value("${mongodb.collection:java_documents}") String collectionName,
                                 @Value("${rag.cache-dir:.rag-cache}") String cacheDir,
                                 @Value("${rag.chunk.max-chars:900}") int maxChars,
                                 @Value("${rag.chunk.overlap-chars:150}") int overlapChars) {
        this.embeddingModel = embeddingModel;
        this.store = store;
        this.extractor = extractor;
        this.properties = properties;
        this.mongoClient = mongoClient;
        this.clock = clock;
        this.databaseName = databaseName;
        this.collectionName = collectionName;
        this.cacheDir = Path.of(cacheDir);
        this.splitter = DocumentSplitters.recursive(maxChars, overlapChars);
    }

    @Override
    public IngestionReport ingest() throws IOException {
        MongoDatabase database = mongoClient.getDatabase(databaseName);
        MongoCollection<org.bson.Document> ingestions = database.getCollection(INGESTIONS_COLLECTION);
        MongoCollection<org.bson.Document> segmentsCollection = database.getCollection(collectionName);

        List<PageReport> reports = new ArrayList<>();
        for (Source source : properties.sources()) {
            for (String url : source.urls()) {
                reports.add(ingestPage(source, url, ingestions, segmentsCollection));
            }
        }
        return new IngestionReport(reports);
    }

    private PageReport ingestPage(Source source, String url, MongoCollection<org.bson.Document> ingestions,
                                  MongoCollection<org.bson.Document> segmentsCollection) throws IOException {
        List<Section> sections = extractor.extract(fetchCached(url), url, source.contentSelector());
        String sha256 = sha256(String.join("\n\n", sections.stream().map(s -> s.title() + "\n" + s.text()).toList()));

        org.bson.Document record = ingestions.find(Filters.eq("_id", url)).first();
        long stored = segmentsCollection.countDocuments(Filters.eq("metadata." + PAGE_KEY, url));
        if (record != null && sha256.equals(record.getString("sha256")) && stored == record.getInteger("segments", -1)) {
            return new PageReport(url, true, sha256, (int) stored);
        }
        if (stored > 0) {
            log.warn("Replacing {} stale or partial segments of {}", stored, url);
            // deleteMany, not drop: dropping the collection would also delete the Atlas vector index
            segmentsCollection.deleteMany(Filters.eq("metadata." + PAGE_KEY, url));
        }
        ingestions.deleteOne(Filters.eq("_id", url));

        List<TextSegment> segments = segment(source, url, sections);
        for (int from = 0; from < segments.size(); from += EMBEDDING_BATCH_SIZE) {
            List<TextSegment> batch = segments.subList(from, Math.min(from + EMBEDDING_BATCH_SIZE, segments.size()));
            List<Embedding> embeddings = embeddingModel.embedAll(batch).content();
            store.addAll(embeddings, batch);
        }
        ingestions.replaceOne(Filters.eq("_id", url),
                new org.bson.Document("_id", url)
                        .append("sha256", sha256)
                        .append("source", source.name())
                        .append("segments", segments.size())
                        .append("ingestedAt", clock.instant()),
                new ReplaceOptions().upsert(true));
        log.info("Ingested {} ({} sections, {} segments)", url, sections.size(), segments.size());
        return new PageReport(url, false, sha256, segments.size());
    }

    /** Chunks every section and prefixes each chunk with its section title, which improves retrieval. */
    private List<TextSegment> segment(Source source, String pageUrl, List<Section> sections) {
        List<TextSegment> segments = new ArrayList<>();
        for (Section section : sections) {
            Metadata metadata = Metadata.from(PAGE_KEY, pageUrl)
                    .put("source", source.name())
                    .put("title", section.title())
                    .put("url", section.url());
            for (TextSegment chunk : splitter.split(Document.from(section.text(), metadata))) {
                segments.add(TextSegment.from(section.title() + "\n" + chunk.text(), metadata.copy()));
            }
        }
        return segments;
    }

    private String fetchCached(String url) throws IOException {
        Path cached = cacheDir.resolve(sha256(url) + ".html");
        if (Files.isRegularFile(cached)) {
            return Files.readString(cached, StandardCharsets.UTF_8);
        }
        String html = fetch(url);
        try {
            Files.createDirectories(cacheDir);
            Files.writeString(cached, html, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            log.warn("Could not cache {} at {}: {}", url, cached, exception.getMessage());
        }
        return html;
    }

    private String fetch(String url) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "OwlInsight-RAG-Ingestion/1.0")
                .GET()
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("Downloading " + url + " failed with HTTP " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while downloading " + url, exception);
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}

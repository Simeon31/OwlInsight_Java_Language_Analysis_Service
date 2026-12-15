package com.owlinsight.owlinsight_java_language_service.dal.stores;

import com.owlinsight.owlinsight_java_language_service.TestcontainersConfiguration;
import com.owlinsight.owlinsight_java_language_service.config.MongoTransactionConfig;
import com.owlinsight.owlinsight_java_language_service.dal.documents.AuditEventDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.AuditEventMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaAnalysisRequestDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaAnalysisRequestMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.DetectedDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.ProposedCorrection;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/** Round-trips the aggregate through a real MongoDB (Testcontainers, requires Docker). */
@Tag("integration")
@DataMongoTest
@Import({TestcontainersConfiguration.class, MongoTransactionConfig.class, JavaAnalysisMongoStore.class})
class JavaAnalysisMongoStoreIntegrationTests {
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String CODE = "class A { int x = 5 }";

    @Autowired
    private JavaAnalysisStore store; // the interface: @Transactional wraps the store in a proxy

    @MockitoSpyBean
    private JavaAnalysisRequestMongoRepository requests;

    @MockitoSpyBean
    private AuditEventMongoRepository auditEvents;

    @Autowired
    private MongoTemplate mongo;

    @Test
    void storesTheAggregateAndDecisions() {
        JavaAnalysisRequest request = completedRequest();
        CorrectionSuggestion suggestion = request.getSuggestions().getFirst();
        accept(request, suggestion);

        JavaAnalysisRequest loaded = store.findByIdForUser(request.getRequestId(), "user-1").orElseThrow();
        assertThat(loaded.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(loaded.correctedCode()).isEqualTo("class A { int x = 5; }");
        assertThat(loaded.getCorrectionCheck()).isEqualTo(CorrectionCheck.PASSED);
        assertThat(loaded.getDiagnostics().getFirst().getRawOutput()).containsEntry("tool", "javac");
        assertThat(loaded.getSuggestions().getFirst().getReferences()).extracting(JavaReference::title).containsExactly("8.3");
        assertThat(store.findByIdForUser(request.getRequestId(), "intruder")).isEmpty();
        assertThat(store.findRecentByUser("user-1", 10))
                .filteredOn(s -> s.requestId().equals(request.getRequestId())).singleElement()
                .satisfies(s -> assertThat(s.preview()).isEqualTo(CODE));
        assertThat(store.findUnfinished()).doesNotContain(request.getRequestId());
    }

    @Test
    void aFailedSaveRollsBackAndKeepsTheStoredResults() {
        JavaAnalysisRequest request = completedRequest();
        // save deletes the old diagnostics and suggestions first; the request itself is written last
        doThrow(new IllegalStateException("Simulated failure")).when(requests).save(any(JavaAnalysisRequestDocument.class));

        assertThatThrownBy(() -> store.save(request)).isInstanceOf(IllegalStateException.class);

        JavaAnalysisRequest loaded = store.findById(request.getRequestId()).orElseThrow();
        assertThat(loaded.getDiagnostics()).hasSize(1);
        assertThat(loaded.getSuggestions()).hasSize(1);
    }

    @Test
    void storesTheAuditEventWithTheDecision() {
        JavaAnalysisRequest request = completedRequest();
        CorrectionSuggestion suggestion = request.getSuggestions().getFirst();
        accept(request, suggestion);

        assertThat(eventsOf(request)).singleElement().satisfies(event -> {
            assertThat(event.getSuggestionId()).isEqualTo(suggestion.getSuggestionId().toString());
            assertThat(event.getOldValue()).isEqualTo("PENDING");
            assertThat(event.getNewValue()).isEqualTo("ACCEPTED");
            assertThat(event.getOccurredAt()).isEqualTo(NOW);
        });
    }

    @Test
    void aFailedAuditEventRollsBackTheDecision() {
        JavaAnalysisRequest request = completedRequest();
        doThrow(new IllegalStateException("Simulated failure")).when(auditEvents).insert(any(AuditEventDocument.class));

        assertThatThrownBy(() -> accept(request, request.getSuggestions().getFirst()))
                .isInstanceOf(IllegalStateException.class);

        JavaAnalysisRequest loaded = store.findById(request.getRequestId()).orElseThrow();
        assertThat(loaded.getSuggestions().getFirst().getUserAction()).isEqualTo(UserAction.PENDING);
        assertThat(eventsOf(request)).isEmpty();
    }

    @Test
    void aFailedAuditEventRollsBackTheAnalysis() {
        JavaAnalysisRequest request = JavaAnalysisRequest.submit("user-1", SourceCode.of(CODE), new JavaVersion(21),
                BuildSystem.MAVEN, null, null, NOW);
        doThrow(new IllegalStateException("Simulated failure")).when(auditEvents).insert(any(AuditEventDocument.class));

        assertThatThrownBy(() -> store.save(request, AuditEvent.submitted(request)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(store.findById(request.getRequestId())).isEmpty();
    }

    private void accept(JavaAnalysisRequest request, CorrectionSuggestion suggestion) {
        CorrectionSuggestion decided = request.decide(suggestion.getSuggestionId(), UserAction.ACCEPTED, NOW);
        store.saveDecision(decided, AuditEvent.decided(request, decided, UserAction.PENDING, NOW));
    }

    private List<AuditEventDocument> eventsOf(JavaAnalysisRequest request) {
        return mongo.find(Query.query(Criteria.where("analysisId").is(request.getRequestId().toString())),
                AuditEventDocument.class);
    }

    /** Stores a request, then completes it with one diagnostic and one suggestion and stores it again. */
    private JavaAnalysisRequest completedRequest() {
        JavaAnalysisRequest request = JavaAnalysisRequest.submit("user-1", SourceCode.of(CODE), new JavaVersion(21),
                BuildSystem.MAVEN, null, null, NOW);
        store.save(request);
        assertThat(store.findUnfinished()).contains(request.getRequestId());

        int at = CODE.indexOf("5") + 1;
        request.start();
        var diagnostics = request.recordDiagnostics(List.of(new DetectedDiagnostic("compiler.err.expected",
                DiagnosticCategory.SYNTAX, DiagnosticSeverity.ERROR, "';' expected", at, at, 1, at + 1,
                Map.of("tool", "javac", "position", 19L))));
        request.complete(List.of(new ProposedCorrection(diagnostics.getFirst().getDiagnosticId(), "", ";", "why",
                List.of(new JavaReference("JLS", "8.3", "https://example", "excerpt")))), NOW);
        request.recordCorrectionCheck(CorrectionCheck.PASSED);
        store.save(request);
        return request;
    }
}

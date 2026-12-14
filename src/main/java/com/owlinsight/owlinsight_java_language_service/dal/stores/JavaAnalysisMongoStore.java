package com.owlinsight.owlinsight_java_language_service.dal.stores;

import com.owlinsight.owlinsight_java_language_service.dal.documents.AuditEventDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.AuditEventMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaAnalysisRequestDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaAnalysisRequestMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaDiagnosticDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaDiagnosticMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaSuggestionDocument;
import com.owlinsight.owlinsight_java_language_service.dal.documents.JavaSuggestionMongoRepository;
import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisSummary;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Stores the aggregate in three collections, following the designed schema. Children are written
 * before the request, so a reader never sees a COMPLETED request without its diagnostics.
 * {@link #save} runs in one MongoDB transaction: a failure half-way (e.g. after the old diagnostics were
 * deleted) rolls everything back instead of leaving a request with missing or partial results.
 * Audit events are inserted in the same transaction as the change they describe.
 */
@Repository
public class JavaAnalysisMongoStore implements JavaAnalysisStore {
    private static final int PREVIEW_LENGTH = 80;

    private final JavaAnalysisRequestMongoRepository requests;
    private final JavaDiagnosticMongoRepository diagnostics;
    private final JavaSuggestionMongoRepository suggestions;
    private final AuditEventMongoRepository auditEvents;

    public JavaAnalysisMongoStore(JavaAnalysisRequestMongoRepository requests,
                                  JavaDiagnosticMongoRepository diagnostics,
                                  JavaSuggestionMongoRepository suggestions,
                                  AuditEventMongoRepository auditEvents) {
        this.requests = requests;
        this.diagnostics = diagnostics;
        this.suggestions = suggestions;
        this.auditEvents = auditEvents;
    }

    @Override
    @Transactional
    public JavaAnalysisRequest save(JavaAnalysisRequest request) {
        String requestId = request.getRequestId().toString();
        suggestions.deleteByRequestId(requestId);
        diagnostics.deleteByRequestId(requestId);
        diagnostics.saveAll(request.getDiagnostics().stream().map(JavaDiagnosticDocument::from).toList());
        suggestions.saveAll(request.getSuggestions().stream().map(JavaSuggestionDocument::from).toList());
        requests.save(JavaAnalysisRequestDocument.from(request));
        return request;
    }

    @Override
    @Transactional
    public JavaAnalysisRequest save(JavaAnalysisRequest request, AuditEvent event) {
        save(request);
        auditEvents.insert(AuditEventDocument.from(event));
        return request;
    }

    @Override
    @Transactional
    public void saveDecision(CorrectionSuggestion suggestion, AuditEvent event) {
        suggestions.save(JavaSuggestionDocument.from(suggestion));
        auditEvents.insert(AuditEventDocument.from(event));
    }

    @Override
    public Optional<JavaAnalysisRequest> findById(UUID requestId) {
        return requests.findById(requestId.toString()).map(this::assemble);
    }

    @Override
    public Optional<JavaAnalysisRequest> findByIdForUser(UUID requestId, String userId) {
        return requests.findByRequestIdAndUserId(requestId.toString(), userId).map(this::assemble);
    }

    @Override
    public List<JavaAnalysisSummary> findRecentByUser(String userId, int limit) {
        return requests.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, limit)).stream()
                .map(document -> new JavaAnalysisSummary(UUID.fromString(document.getRequestId()),
                        JavaVersion.parse(document.getJavaVersion()), document.getStatus(),
                        preview(document.getSourceCode()), document.getCreatedAt(), document.getCompletedAt()))
                .toList();
    }

    @Override
    public List<UUID> findUnfinished() {
        return requests.findByStatusIn(List.of(AnalysisStatus.QUEUED, AnalysisStatus.PROCESSING)).stream()
                .map(document -> UUID.fromString(document.getRequestId()))
                .toList();
    }

    private JavaAnalysisRequest assemble(JavaAnalysisRequestDocument document) {
        Map<String, CorrectionSuggestion> suggestionByDiagnostic = suggestions.findByRequestId(document.getRequestId())
                .stream()
                .map(JavaSuggestionDocument::toModel)
                .collect(Collectors.toMap(s -> s.getDiagnosticId().toString(), Function.identity()));
        List<JavaDiagnostic> found = diagnostics.findByRequestId(document.getRequestId()).stream()
                .map(d -> d.toModel(suggestionByDiagnostic.get(d.getDiagnosticId())))
                .toList();
        return document.toModel(found);
    }

    private static String preview(String code) {
        String firstLine = code == null ? "" : code.lines().map(String::strip)
                .filter(line -> !line.isEmpty()).findFirst().orElse("");
        return firstLine.length() > PREVIEW_LENGTH ? firstLine.substring(0, PREVIEW_LENGTH) + "..." : firstLine;
    }
}

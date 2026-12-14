package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisSummary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Keeps aggregates in memory. Shares instances, so decisions are visible without saveDecision. */
class InMemoryJavaAnalysisStore implements JavaAnalysisStore {
    final Map<UUID, JavaAnalysisRequest> byId = new LinkedHashMap<>();
    final List<AuditEvent> events = new ArrayList<>();
    int saves;
    /** When set, the next save of a request in this status throws, as a lost database connection would. */
    AnalysisStatus failNextSaveOf;

    @Override
    public JavaAnalysisRequest save(JavaAnalysisRequest request) {
        if (request.getStatus() == failNextSaveOf) {
            failNextSaveOf = null;
            throw new IllegalStateException("Simulated database failure");
        }
        saves++;
        byId.put(request.getRequestId(), request);
        return request;
    }

    @Override
    public JavaAnalysisRequest save(JavaAnalysisRequest request, AuditEvent event) {
        save(request);
        events.add(event);
        return request;
    }

    @Override
    public void saveDecision(CorrectionSuggestion suggestion, AuditEvent event) {
        events.add(event);
    }

    @Override
    public Optional<JavaAnalysisRequest> findById(UUID requestId) {
        return Optional.ofNullable(byId.get(requestId));
    }

    @Override
    public Optional<JavaAnalysisRequest> findByIdForUser(UUID requestId, String userId) {
        return findById(requestId).filter(r -> r.isOwnedBy(userId));
    }

    @Override
    public List<JavaAnalysisSummary> findRecentByUser(String userId, int limit) {
        return byId.values().stream().filter(r -> r.isOwnedBy(userId))
                .sorted(Comparator.comparing(JavaAnalysisRequest::getCreatedAt).reversed())
                .limit(limit)
                .map(r -> new JavaAnalysisSummary(r.getRequestId(), r.getJavaVersion(), r.getStatus(), "",
                        r.getCreatedAt(), r.getCompletedAt()))
                .toList();
    }

    @Override
    public List<UUID> findUnfinished() {
        return byId.values().stream()
                .filter(r -> r.getStatus() == AnalysisStatus.QUEUED || r.getStatus() == AnalysisStatus.PROCESSING)
                .map(JavaAnalysisRequest::getRequestId).toList();
    }
}

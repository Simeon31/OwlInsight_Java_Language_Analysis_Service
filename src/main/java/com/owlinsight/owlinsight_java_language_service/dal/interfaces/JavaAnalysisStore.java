package com.owlinsight.owlinsight_java_language_service.dal.interfaces;

import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisSummary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persists {@link JavaAnalysisRequest} aggregates with their diagnostics and suggestions. */
public interface JavaAnalysisStore {
    /**
     * Saves the whole aggregate. Its stored diagnostics and suggestions are replaced by the current ones,
     * and the request itself is written last, so a request never appears COMPLETED without its results.
     */
    JavaAnalysisRequest save(JavaAnalysisRequest request);

    /** Like {@link #save(JavaAnalysisRequest)}, and adds the event to the audit log: both are stored or neither. */
    JavaAnalysisRequest save(JavaAnalysisRequest request, AuditEvent event);

    /**
     * Saves the user's decision on one suggestion, leaving the rest of the aggregate untouched, and adds the
     * event to the audit log: both are stored or neither.
     */
    void saveDecision(CorrectionSuggestion suggestion, AuditEvent event);

    Optional<JavaAnalysisRequest> findById(UUID requestId);

    /** Returns the request only if it belongs to the given user. */
    Optional<JavaAnalysisRequest> findByIdForUser(UUID requestId, String userId);

    /** The user's most recent requests, newest first. */
    List<JavaAnalysisSummary> findRecentByUser(String userId, int limit);

    /** Requests that are QUEUED or PROCESSING. */
    List<UUID> findUnfinished();
}

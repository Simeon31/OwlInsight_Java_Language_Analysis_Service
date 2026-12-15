package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AuditEventType;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;

import java.time.Instant;
import java.util.UUID;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireNonNull;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * One entry of the audit log: something that happened to a user's analysis. Events are only ever added,
 * so they keep what the analysis itself overwrites, e.g. earlier decisions and the reason of a failed run.
 * They refer to the code by {@code analysisId} and never contain it. The English service uses the same fields.
 *
 * @param analysisId    the {@link JavaAnalysisRequest#getRequestId() request id} of the analysis
 * @param suggestionId  only for decisions
 * @param oldValue      the status or decision before the event; null for a new analysis
 * @param newValue      the status or decision after the event
 * @param detail        the failure reason of a failed analysis
 * @param model         the model that produced the suggestions; null if none was used
 * @param promptVersion the version of the prompt given to that model
 */
public record AuditEvent(UUID eventId, AuditEventType eventType, String userId, UUID analysisId, UUID suggestionId,
                         String oldValue, String newValue, String detail, String model, String promptVersion,
                         Instant occurredAt) {
    public AuditEvent {
        requireNonNull(eventId, "eventId");
        requireNonNull(eventType, "eventType");
        requireText(userId, "userId");
        requireNonNull(analysisId, "analysisId");
        requireText(newValue, "newValue");
        requireNonNull(occurredAt, "occurredAt");
    }

    public static AuditEvent submitted(JavaAnalysisRequest request) {
        return statusChange(AuditEventType.ANALYSIS_SUBMITTED, request, null, null, request.getCreatedAt());
    }

    /** @param modelVersion the model that was asked for corrections, or null if the code had no errors */
    public static AuditEvent completed(JavaAnalysisRequest request, ModelVersion modelVersion) {
        return statusChange(AuditEventType.ANALYSIS_COMPLETED, request, AnalysisStatus.PROCESSING, modelVersion,
                request.getCompletedAt());
    }

    public static AuditEvent failed(JavaAnalysisRequest request, AnalysisStatus previous) {
        return statusChange(AuditEventType.ANALYSIS_FAILED, request, previous, null, request.getCompletedAt());
    }

    public static AuditEvent rerun(JavaAnalysisRequest request, Instant now) {
        return statusChange(AuditEventType.ANALYSIS_RERUN, request, AnalysisStatus.FAILED, null, now);
    }

    public static AuditEvent decided(JavaAnalysisRequest request, CorrectionSuggestion suggestion,
                                     UserAction previous, Instant now) {
        return new AuditEvent(UUID.randomUUID(), AuditEventType.SUGGESTION_DECIDED, request.getUserId(),
                request.getRequestId(), suggestion.getSuggestionId(), previous.name(),
                suggestion.getUserAction().name(), null, null, null, now);
    }

    private static AuditEvent statusChange(AuditEventType type, JavaAnalysisRequest request, AnalysisStatus previous,
                                           ModelVersion modelVersion, Instant occurredAt) {
        return new AuditEvent(UUID.randomUUID(), type, request.getUserId(), request.getRequestId(), null,
                previous == null ? null : previous.name(), request.getStatus().name(), request.getFailureReason(),
                modelVersion == null ? null : modelVersion.model(),
                modelVersion == null ? null : modelVersion.promptVersion(), occurredAt);
    }
}

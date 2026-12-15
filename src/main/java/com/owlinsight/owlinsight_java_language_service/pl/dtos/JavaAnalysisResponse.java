package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An analysis request with its results. While status is QUEUED or PROCESSING, poll GET again.
 * {@code correctedCode} is sourceCode with every ACCEPTED suggestion applied; it equals sourceCode
 * until the user accepts something. {@code correctionCheck} says whether javac accepts the syntax of the code
 * with <em>all</em> suggestions applied; null means there was nothing to check or the check could not run.
 * On FAILED, {@code failureReason} says why and POST .../rerun retries.
 */
public record JavaAnalysisResponse(
        UUID requestId,
        UUID analysisId,
        UUID inputVersionId,
        String javaVersion,
        BuildSystem buildSystem,
        AnalysisStatus status,
        String failureReason,
        String sourceCode,
        String correctedCode,
        CorrectionCheck correctionCheck,
        long pendingSuggestions,
        Instant createdAt,
        Instant completedAt,
        List<DiagnosticResponse> diagnostics) {

    public static JavaAnalysisResponse from(JavaAnalysisRequest request) {
        return new JavaAnalysisResponse(request.getRequestId(), request.getAnalysisId(), request.getInputVersionId(),
                request.getJavaVersion().release(), request.getBuildSystem(), request.getStatus(),
                request.getFailureReason(), request.getSourceCode().text(), request.correctedCode(),
                request.getCorrectionCheck(), request.countPendingSuggestions(), request.getCreatedAt(), request.getCompletedAt(),
                request.getDiagnostics().stream().map(DiagnosticResponse::from).toList());
    }
}

package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * A short view of a request for the user's history list, without its diagnostics.
 *
 * @param preview the first line of the code that is not blank, shortened
 */
public record JavaAnalysisSummary(
        UUID requestId,
        JavaVersion javaVersion,
        AnalysisStatus status,
        String preview,
        Instant createdAt,
        Instant completedAt) {
}

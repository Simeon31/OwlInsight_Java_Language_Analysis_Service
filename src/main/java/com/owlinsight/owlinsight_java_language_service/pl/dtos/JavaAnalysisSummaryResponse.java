package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisSummary;

import java.time.Instant;
import java.util.UUID;

public record JavaAnalysisSummaryResponse(
        UUID requestId,
        String javaVersion,
        AnalysisStatus status,
        String preview,
        Instant createdAt,
        Instant completedAt) {

    public static JavaAnalysisSummaryResponse from(JavaAnalysisSummary summary) {
        return new JavaAnalysisSummaryResponse(summary.requestId(), summary.javaVersion().release(),
                summary.status(), summary.preview(), summary.createdAt(), summary.completedAt());
    }
}

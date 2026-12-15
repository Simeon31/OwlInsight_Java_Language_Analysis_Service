package com.owlinsight.owlinsight_java_language_service.domain.enums;

/**
 * Lifecycle of a {@code JavaAnalysisRequest}: QUEUED -> PROCESSING -> COMPLETED or FAILED.
 * A FAILED request can be queued again (re-run).
 */
public enum AnalysisStatus {
    QUEUED,
    PROCESSING,
    COMPLETED,
    FAILED;

    public boolean isFinished() {
        return this == COMPLETED || this == FAILED;
    }
}

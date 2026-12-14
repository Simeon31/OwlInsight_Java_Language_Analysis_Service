package com.owlinsight.owlinsight_java_language_service.domain.enums;

/** What happened to an analysis or to one of its suggestions. */
public enum AuditEventType {
    ANALYSIS_SUBMITTED,
    ANALYSIS_COMPLETED,
    ANALYSIS_FAILED,
    ANALYSIS_RERUN,
    /** The user accepted, rejected or undid a decision; the old and new value tell which. */
    SUGGESTION_DECIDED
}

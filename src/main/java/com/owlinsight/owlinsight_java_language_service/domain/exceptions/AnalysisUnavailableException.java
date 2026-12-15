package com.owlinsight.owlinsight_java_language_service.domain.exceptions;

/**
 * Thrown when the compiler, the language model or the knowledge base cannot produce an analysis.
 * The request is then marked FAILED with this message, so the user can re-run it.
 */
public class AnalysisUnavailableException extends RuntimeException {
    public AnalysisUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

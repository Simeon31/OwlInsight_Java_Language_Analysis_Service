package com.owlinsight.owlinsight_java_language_service.domain.exceptions;

/**
 * Thrown when an operation is not allowed in the request's current state, e.g. deciding on a
 * suggestion before the analysis has completed, or re-running an analysis that did not fail.
 */
public class InvalidStateTransitionException extends RuntimeException {
    public InvalidStateTransitionException(String message) {
        super(message);
    }
}

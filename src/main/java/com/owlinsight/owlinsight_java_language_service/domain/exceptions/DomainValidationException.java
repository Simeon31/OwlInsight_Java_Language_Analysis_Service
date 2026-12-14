package com.owlinsight.owlinsight_java_language_service.domain.exceptions;

/**
 * Thrown when a domain object would be created or changed into an invalid state.
 */
public class DomainValidationException extends RuntimeException {
    public DomainValidationException(String message) {
        super(message);
    }

    /** Throws with the given message unless the condition holds. */
    public static void require(boolean condition, String message) {
        if (!condition) {
            throw new DomainValidationException(message);
        }
    }

    public static <T> T requireNonNull(T value, String name) {
        require(value != null, name + " is required");
        return value;
    }

    public static String requireText(String value, String name) {
        require(value != null && !value.isBlank(), name + " must not be blank");
        return value;
    }
}

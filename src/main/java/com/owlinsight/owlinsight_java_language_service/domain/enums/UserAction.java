package com.owlinsight.owlinsight_java_language_service.domain.enums;

/**
 * The user's decision on a suggested correction. Every suggestion starts as PENDING.
 * Setting it back to PENDING undoes an earlier decision.
 */
public enum UserAction {
    PENDING,
    ACCEPTED,
    REJECTED
}

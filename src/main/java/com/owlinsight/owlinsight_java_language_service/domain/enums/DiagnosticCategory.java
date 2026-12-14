package com.owlinsight.owlinsight_java_language_service.domain.enums;

/**
 * Kind of problem a diagnostic reports. This service detects SYNTAX and LANGUAGE_LEVEL problems
 * (a construct the chosen Java release does not support, e.g. a record on Java 8); the other values
 * are reserved for later analysis types (type checking, name resolution, API usage).
 */
public enum DiagnosticCategory {
    SYNTAX,
    LANGUAGE_LEVEL,
    TYPE,
    SCOPE,
    API,
    OTHER
}

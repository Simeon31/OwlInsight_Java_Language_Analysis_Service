package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;

import java.util.Map;

/**
 * A problem reported by the syntax checker, before it is recorded on a request.
 *
 * @param code      the compiler's message key, e.g. {@code compiler.err.expected}
 * @param rawOutput the compiler's diagnostic as reported, kept for auditing and debugging
 */
public record DetectedDiagnostic(
        String code,
        DiagnosticCategory category,
        DiagnosticSeverity severity,
        String message,
        int startOffset,
        int endOffset,
        int lineNumber,
        int columnNumber,
        Map<String, Object> rawOutput) {

    public DetectedDiagnostic {
        rawOutput = rawOutput == null ? Map.of() : Map.copyOf(rawOutput);
    }
}

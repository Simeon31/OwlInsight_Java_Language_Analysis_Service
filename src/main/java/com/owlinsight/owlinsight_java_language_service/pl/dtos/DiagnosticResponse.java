package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;

import java.util.UUID;

/**
 * A problem javac reported. {@code suggestion} is null when no safe correction could be proposed
 * (e.g. an error that is only a consequence of an earlier one).
 */
public record DiagnosticResponse(
        UUID diagnosticId,
        String code,
        DiagnosticCategory category,
        DiagnosticSeverity severity,
        String message,
        int startOffset,
        int endOffset,
        int lineNumber,
        int columnNumber,
        SuggestionResponse suggestion) {

    public static DiagnosticResponse from(JavaDiagnostic diagnostic) {
        return new DiagnosticResponse(diagnostic.getDiagnosticId(), diagnostic.getCode(), diagnostic.getCategory(),
                diagnostic.getSeverity(), diagnostic.getMessage(), diagnostic.getStartOffset(),
                diagnostic.getEndOffset(), diagnostic.getLineNumber(), diagnostic.getColumnNumber(),
                diagnostic.suggestion().map(SuggestionResponse::from).orElse(null));
    }
}

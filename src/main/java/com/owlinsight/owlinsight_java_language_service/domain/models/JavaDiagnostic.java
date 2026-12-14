package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import lombok.AccessLevel;
import lombok.Getter;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.require;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireNonNull;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * A problem the compiler found in a request's code, with at most one suggested correction.
 * The compiler's findings never change; only the suggestion is attached once, when the analysis completes.
 */
@Getter
public class JavaDiagnostic {
    /** Orders diagnostics by their position in the code. */
    public static final Comparator<JavaDiagnostic> BY_POSITION =
            Comparator.comparingInt(JavaDiagnostic::getStartOffset).thenComparingInt(JavaDiagnostic::getEndOffset);

    private final UUID diagnosticId;
    private final UUID requestId;
    private final String code;
    private final DiagnosticCategory category;
    private final DiagnosticSeverity severity;
    private final String message;
    private final int startOffset; // inclusive
    private final int endOffset;   // exclusive; equal to startOffset for a position between characters
    private final int lineNumber;  // 1-based
    private final int columnNumber; // 1-based
    private final Map<String, Object> rawOutput;
    @Getter(AccessLevel.NONE)
    private CorrectionSuggestion suggestion;

    private JavaDiagnostic(UUID diagnosticId, UUID requestId, String code, DiagnosticCategory category,
                           DiagnosticSeverity severity, String message, int startOffset, int endOffset,
                           int lineNumber, int columnNumber, Map<String, Object> rawOutput,
                           CorrectionSuggestion suggestion) {
        this.diagnosticId = requireNonNull(diagnosticId, "diagnosticId");
        this.requestId = requireNonNull(requestId, "requestId");
        this.code = requireText(code, "code");
        this.category = requireNonNull(category, "category");
        this.severity = requireNonNull(severity, "severity");
        this.message = requireText(message, "message");
        require(startOffset >= 0 && startOffset <= endOffset, "Diagnostic span is invalid");
        require(lineNumber >= 1 && columnNumber >= 1, "lineNumber and columnNumber are 1-based");
        this.startOffset = startOffset;
        this.endOffset = endOffset;
        this.lineNumber = lineNumber;
        this.columnNumber = columnNumber;
        this.rawOutput = rawOutput == null ? Map.of() : Map.copyOf(rawOutput);
        if (suggestion != null) {
            attach(suggestion);
        }
    }

    /** Records a detected problem on the request, with a new id. */
    static JavaDiagnostic record(UUID requestId, DetectedDiagnostic detected) {
        return new JavaDiagnostic(UUID.randomUUID(), requestId, detected.code(), detected.category(),
                detected.severity(), detected.message(), detected.startOffset(), detected.endOffset(),
                detected.lineNumber(), detected.columnNumber(), detected.rawOutput(), null);
    }

    /** Rebuilds a stored diagnostic, with its suggestion if it has one. */
    public static JavaDiagnostic restore(UUID diagnosticId, UUID requestId, String code, DiagnosticCategory category,
                                         DiagnosticSeverity severity, String message, int startOffset, int endOffset,
                                         int lineNumber, int columnNumber, Map<String, Object> rawOutput,
                                         CorrectionSuggestion suggestion) {
        return new JavaDiagnostic(diagnosticId, requestId, code, category, severity, message,
                startOffset, endOffset, lineNumber, columnNumber, rawOutput, suggestion);
    }

    public Optional<CorrectionSuggestion> suggestion() {
        return Optional.ofNullable(suggestion);
    }

    public boolean hasSuggestion() {
        return suggestion != null;
    }

    void attach(CorrectionSuggestion correction) {
        require(this.suggestion == null, "A diagnostic has at most one suggestion");
        require(correction.getDiagnosticId().equals(diagnosticId), "The suggestion belongs to another diagnostic");
        require(correction.getRequestId().equals(requestId), "The suggestion belongs to another request");
        this.suggestion = correction;
    }
}

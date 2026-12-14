package com.owlinsight.owlinsight_java_language_service.domain.models;

import java.util.List;
import java.util.UUID;

/**
 * A correction proposed by the advisor for one diagnostic, before it is located in the code.
 * {@code originalText} is the exact span of code the correction replaces; it is empty for a pure
 * insertion at the diagnostic's position (e.g. a missing semicolon).
 */
public record ProposedCorrection(
        UUID diagnosticId,
        String originalText,
        String suggestedText,
        String explanation,
        List<JavaReference> references) {

    public ProposedCorrection {
        references = references == null ? List.of() : List.copyOf(references);
    }

    /** True if the proposal names a span (possibly empty) and actually changes it. */
    public boolean changesCode() {
        return diagnosticId != null && originalText != null && suggestedText != null
                && !suggestedText.equals(originalText);
    }

    public boolean isInsertion() {
        return originalText != null && originalText.isEmpty();
    }
}

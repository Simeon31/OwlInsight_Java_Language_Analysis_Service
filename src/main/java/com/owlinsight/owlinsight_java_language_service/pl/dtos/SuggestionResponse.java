package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A proposed correction. Offsets index into the request's sourceCode (start inclusive, end exclusive);
 * an empty span (start == end) is an insertion. A preview is sourceCode with
 * [startOffset, endOffset) replaced by suggestedText.
 */
public record SuggestionResponse(
        UUID suggestionId,
        int startOffset,
        int endOffset,
        String originalText,
        String suggestedText,
        String explanation,
        List<JavaReference> references,
        UserAction userAction,
        Instant createdAt,
        Instant decidedAt) {

    public static SuggestionResponse from(CorrectionSuggestion suggestion) {
        return new SuggestionResponse(suggestion.getSuggestionId(), suggestion.getStartOffset(),
                suggestion.getEndOffset(), suggestion.getOriginalText(), suggestion.getSuggestedText(),
                suggestion.getExplanation(), suggestion.getReferences(), suggestion.getUserAction(),
                suggestion.getCreatedAt(), suggestion.getDecidedAt());
    }
}

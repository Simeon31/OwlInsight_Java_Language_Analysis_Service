package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import lombok.Getter;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.require;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireNonNull;

/**
 * A correction of one diagnostic that the user can preview, accept or reject.
 * <p>
 * Invariants: the span {@code [startOffset, endOffset)} has the length of {@code originalText}
 * (an empty span is an insertion), the suggestion changes that text, and {@code decidedAt} is set
 * exactly when the user has decided. Only the decision can change after creation.
 */
@Getter
public class CorrectionSuggestion {
    /**
     * Order in which accepted suggestions are applied: from the end of the code backwards, so earlier
     * offsets stay valid. At equal starts the longer span goes first, so an insertion at position p
     * is applied after a replacement that starts at p.
     */
    static final Comparator<CorrectionSuggestion> APPLY_ORDER =
            Comparator.comparingInt(CorrectionSuggestion::getStartOffset)
                    .thenComparingInt(CorrectionSuggestion::getEndOffset)
                    .reversed();

    private final UUID suggestionId;
    private final UUID diagnosticId;
    private final UUID requestId;
    private final int startOffset; // inclusive, index into the request's source code
    private final int endOffset;   // exclusive
    private final String originalText;
    private final String suggestedText;
    private final String explanation;
    private final List<JavaReference> references;
    private final Instant createdAt;
    private UserAction userAction;
    private Instant decidedAt;

    private CorrectionSuggestion(UUID suggestionId, UUID diagnosticId, UUID requestId, int startOffset,
                                 String originalText, String suggestedText, String explanation,
                                 List<JavaReference> references, UserAction userAction,
                                 Instant createdAt, Instant decidedAt) {
        this.suggestionId = requireNonNull(suggestionId, "suggestionId");
        this.diagnosticId = requireNonNull(diagnosticId, "diagnosticId");
        this.requestId = requireNonNull(requestId, "requestId");
        this.originalText = requireNonNull(originalText, "originalText");
        this.suggestedText = requireNonNull(suggestedText, "suggestedText");
        require(!suggestedText.equals(originalText), "A suggestion must change the code");
        require(startOffset >= 0, "startOffset must not be negative");
        this.startOffset = startOffset;
        this.endOffset = startOffset + originalText.length();
        this.explanation = explanation;
        this.references = references == null ? List.of() : List.copyOf(references);
        this.createdAt = requireNonNull(createdAt, "createdAt");
        this.userAction = requireNonNull(userAction, "userAction");
        require((userAction == UserAction.PENDING) == (decidedAt == null),
                "decidedAt must be set exactly when the suggestion is decided");
        this.decidedAt = decidedAt;
    }

    /** A new, PENDING suggestion for the proposal, located at {@code startOffset} in the code. */
    static CorrectionSuggestion propose(UUID requestId, ProposedCorrection proposal, int startOffset, Instant now) {
        return new CorrectionSuggestion(UUID.randomUUID(), proposal.diagnosticId(), requestId, startOffset,
                proposal.originalText(), proposal.suggestedText(), proposal.explanation(),
                proposal.references(), UserAction.PENDING, now, null);
    }

    /** Rebuilds a stored suggestion. {@code endOffset} must match the stored span. */
    public static CorrectionSuggestion restore(UUID suggestionId, UUID diagnosticId, UUID requestId,
                                               int startOffset, int endOffset, String originalText,
                                               String suggestedText, String explanation,
                                               List<JavaReference> references, UserAction userAction,
                                               Instant createdAt, Instant decidedAt) {
        CorrectionSuggestion suggestion = new CorrectionSuggestion(suggestionId, diagnosticId, requestId,
                startOffset, originalText, suggestedText, explanation, references, userAction, createdAt, decidedAt);
        require(suggestion.endOffset == endOffset, "endOffset does not match originalText");
        return suggestion;
    }

    /** Records the user's decision. Decisions can be changed; PENDING undoes a previous decision. */
    void decide(UserAction action, Instant now) {
        requireNonNull(action, "userAction");
        this.userAction = action;
        this.decidedAt = action == UserAction.PENDING ? null : requireNonNull(now, "now");
    }

    public boolean isAccepted() {
        return userAction == UserAction.ACCEPTED;
    }

    public boolean isInsertion() {
        return startOffset == endOffset;
    }

    /**
     * True if this suggestion and the span {@code [start, end)} cannot both be applied.
     * Two insertions conflict at the same position; an insertion conflicts with a replacement
     * only strictly inside it, so "x" + insert-after-x is fine.
     */
    boolean conflictsWith(int start, int end) {
        boolean otherIsInsertion = start == end;
        if (isInsertion() && otherIsInsertion) {
            return start == startOffset;
        }
        if (otherIsInsertion) {
            return startOffset < start && start < endOffset;
        }
        if (isInsertion()) {
            return start < startOffset && startOffset < end;
        }
        return start < endOffset && startOffset < end;
    }

    /** Replaces this suggestion's span in {@code code} with the suggested text. */
    void applyTo(StringBuilder code) {
        code.replace(startOffset, endOffset, suggestedText);
    }
}

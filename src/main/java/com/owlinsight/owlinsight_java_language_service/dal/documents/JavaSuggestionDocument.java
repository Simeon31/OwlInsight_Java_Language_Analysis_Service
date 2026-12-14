package com.owlinsight.owlinsight_java_language_service.dal.documents;

import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code java_analysis.java_suggestion}: the correction proposed for a diagnostic and the user's decision.
 * Not in the original schema; kept apart from java_diagnostic so compiler output stays exactly as reported.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Document("java_suggestion")
public class JavaSuggestionDocument {
    @MongoId
    private String suggestionId;
    @Field("diagnostic_id")
    @Indexed(unique = true)
    private String diagnosticId;
    @Field("request_id")
    @Indexed
    private String requestId;
    @Field("start_offset")
    private int startOffset;
    @Field("end_offset")
    private int endOffset;
    @Field("original_text")
    private String originalText;
    @Field("suggested_text")
    private String suggestedText;
    @Field("explanation")
    private String explanation;
    @Field("references")
    private List<JavaReference> references;
    @Field("user_action")
    private UserAction userAction; // PENDING until the user accepts or rejects the suggestion
    @Field("created_at")
    private Instant createdAt;
    @Field("decided_at")
    private Instant decidedAt;

    public static JavaSuggestionDocument from(CorrectionSuggestion model) {
        return new JavaSuggestionDocument(model.getSuggestionId().toString(), model.getDiagnosticId().toString(),
                model.getRequestId().toString(), model.getStartOffset(), model.getEndOffset(),
                model.getOriginalText(), model.getSuggestedText(), model.getExplanation(), model.getReferences(),
                model.getUserAction(), model.getCreatedAt(), model.getDecidedAt());
    }

    public CorrectionSuggestion toModel() {
        return CorrectionSuggestion.restore(UUID.fromString(suggestionId), UUID.fromString(diagnosticId),
                UUID.fromString(requestId), startOffset, endOffset, originalText, suggestedText, explanation,
                references, userAction, createdAt, decidedAt);
    }
}

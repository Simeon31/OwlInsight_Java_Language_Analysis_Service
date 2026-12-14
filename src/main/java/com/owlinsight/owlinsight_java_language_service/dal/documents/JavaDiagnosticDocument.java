package com.owlinsight.owlinsight_java_language_service.dal.documents;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.util.Map;
import java.util.UUID;

/** {@code java_analysis.java_diagnostic}: one compiler finding. raw_output keeps javac's report as-is. */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Document("java_diagnostic")
public class JavaDiagnosticDocument {
    @MongoId
    private String diagnosticId;
    @Field("request_id")
    @Indexed
    private String requestId;
    @Field("code")
    private String code;
    @Field("category")
    private DiagnosticCategory category;
    @Field("severity")
    private DiagnosticSeverity severity;
    @Field("message")
    private String message;
    @Field("start_offset")
    private int startOffset;
    @Field("end_offset")
    private int endOffset;
    @Field("line_number")
    private int lineNumber;
    @Field("column_number")
    private int columnNumber;
    @Field("raw_output")
    private Map<String, Object> rawOutput;

    public static JavaDiagnosticDocument from(JavaDiagnostic model) {
        return new JavaDiagnosticDocument(model.getDiagnosticId().toString(), model.getRequestId().toString(),
                model.getCode(), model.getCategory(), model.getSeverity(), model.getMessage(),
                model.getStartOffset(), model.getEndOffset(), model.getLineNumber(), model.getColumnNumber(),
                model.getRawOutput());
    }

    public JavaDiagnostic toModel(CorrectionSuggestion suggestion) {
        return JavaDiagnostic.restore(UUID.fromString(diagnosticId), UUID.fromString(requestId), code, category,
                severity, message, startOffset, endOffset, lineNumber, columnNumber, rawOutput, suggestion);
    }
}

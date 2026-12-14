package com.owlinsight.owlinsight_java_language_service.dal.documents;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code java_analysis.java_analysis_request}. Fields follow the designed schema; user_id, source_code,
 * failure_reason and correction_check were added so the service can enforce ownership, re-run, explain
 * failures and say whether the suggested corrections work.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Document("java_analysis_request")
@CompoundIndex(name = "user_recent", def = "{'user_id': 1, 'created_at': -1}")
public class JavaAnalysisRequestDocument {
    @MongoId
    private String requestId;
    @Field("user_id")
    private String userId;
    @Field("analysis_id")
    private String analysisId;
    @Field("input_version_id")
    private String inputVersionId;
    @Field("java_version")
    private String javaVersion;
    @Field("build_system")
    private BuildSystem buildSystem;
    @Field("source_code")
    private String sourceCode;
    @Field("status")
    @Indexed
    private AnalysisStatus status;
    @Field("failure_reason")
    private String failureReason;
    @Field("created_at")
    private Instant createdAt;
    @Field("completed_at")
    private Instant completedAt;
    @Field("correction_check")
    private CorrectionCheck correctionCheck; // missing on requests stored before the check existed

    public static JavaAnalysisRequestDocument from(JavaAnalysisRequest model) {
        return new JavaAnalysisRequestDocument(
                model.getRequestId().toString(), model.getUserId(),
                toText(model.getAnalysisId()), toText(model.getInputVersionId()),
                model.getJavaVersion().release(), model.getBuildSystem(), model.getSourceCode().text(),
                model.getStatus(), model.getFailureReason(), model.getCreatedAt(), model.getCompletedAt(),
                model.getCorrectionCheck());
    }

    public JavaAnalysisRequest toModel(List<JavaDiagnostic> diagnostics) {
        return JavaAnalysisRequest.restore(UUID.fromString(requestId), userId, toUuid(analysisId),
                toUuid(inputVersionId), JavaVersion.parse(javaVersion), buildSystem, SourceCode.of(sourceCode),
                status, failureReason, createdAt, completedAt, correctionCheck, diagnostics);
    }

    private static String toText(UUID id) {
        return id == null ? null : id.toString();
    }

    private static UUID toUuid(String id) {
        return id == null ? null : UUID.fromString(id);
    }
}

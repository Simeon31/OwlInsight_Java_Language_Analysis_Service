package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Body of POST /api/java-analyses.
 *
 * @param javaVersion    release to check against, e.g. "21"; the service default when omitted
 * @param buildSystem    NONE (default), MAVEN or GRADLE
 * @param analysisId     optional id of the analysis in the Analysis service
 * @param inputVersionId optional id of the input version in the Analysis service
 */
public record JavaAnalysisRequestBody(
        @NotBlank(message = "sourceCode must not be blank")
        @Size(max = SourceCode.MAX_LENGTH, message = "sourceCode must be at most " + SourceCode.MAX_LENGTH + " characters")
        String sourceCode,
        @Pattern(regexp = "^(1\\.)?\\d{1,2}$", message = "javaVersion must be a Java release number such as 21")
        String javaVersion,
        BuildSystem buildSystem,
        UUID analysisId,
        UUID inputVersionId) {
}

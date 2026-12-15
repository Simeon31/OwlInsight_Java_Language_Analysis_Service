package com.owlinsight.owlinsight_java_language_service.pl.controllers;

import com.owlinsight.owlinsight_java_language_service.bll.services.JavaAnalysisService;
import com.owlinsight.owlinsight_java_language_service.bll.services.JavaVersionCatalog;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.pl.dtos.DecisionRequest;
import com.owlinsight.owlinsight_java_language_service.pl.dtos.JavaAnalysisRequestBody;
import com.owlinsight.owlinsight_java_language_service.pl.dtos.JavaAnalysisResponse;
import com.owlinsight.owlinsight_java_language_service.pl.dtos.JavaAnalysisSummaryResponse;
import com.owlinsight.owlinsight_java_language_service.pl.dtos.JavaVersionsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Java syntax analysis. The caller (API gateway) authenticates the end user and forwards their identity
 * in the X-User-Id header; analyses are only visible to that user.
 *
 * <p>Flow: POST the code (202, status QUEUED) -> poll GET until COMPLETED or FAILED -> PATCH each suggestion
 * to ACCEPTED or REJECTED (correctedCode follows) -> on FAILED, POST .../rerun.
 */
@RestController
@RequestMapping("/api/java-analyses")
@Tag(name = "Java analyses", description = "Detect Java syntax errors and review the proposed corrections")
public class JavaAnalysisController {
    public static final String USER_ID_HEADER = "X-User-Id";

    private final JavaAnalysisService service;
    private final JavaVersionCatalog versions;

    public JavaAnalysisController(JavaAnalysisService service, JavaVersionCatalog versions) {
        this.service = service;
        this.versions = versions;
    }

    @GetMapping("/java-versions")
    @Operation(summary = "Java releases available for the language profile")
    public JavaVersionsResponse javaVersions() {
        return new JavaVersionsResponse(versions.supported().stream().map(JavaVersion::release).toList(),
                versions.defaultVersion().release());
    }

    @PostMapping
    @Operation(summary = "Submit Java code for analysis",
            description = "Stores the request and analyses it in the background. Returns 202 with status QUEUED; "
                    + "poll the Location URL until the status is COMPLETED or FAILED.")
    public ResponseEntity<JavaAnalysisResponse> submit(
            @Parameter(description = "End user ID forwarded by the gateway")
            @RequestHeader(USER_ID_HEADER) @NotBlank @Size(max = 128) String userId,
            @Valid @RequestBody JavaAnalysisRequestBody body) {
        JavaAnalysisRequest request = service.submit(userId, body.sourceCode(), body.javaVersion(),
                body.buildSystem(), body.analysisId(), body.inputVersionId());
        return accepted(request);
    }

    @GetMapping
    @Operation(summary = "The user's recent analyses, newest first")
    public List<JavaAnalysisSummaryResponse> recent(
            @RequestHeader(USER_ID_HEADER) @NotBlank @Size(max = 128) String userId,
            @RequestParam(defaultValue = "20") int limit) {
        return service.recent(userId, limit).stream().map(JavaAnalysisSummaryResponse::from).toList();
    }

    @GetMapping("/{requestId}")
    @Operation(summary = "Get an analysis with its diagnostics, suggestions and the corrected code")
    public JavaAnalysisResponse find(
            @RequestHeader(USER_ID_HEADER) @NotBlank @Size(max = 128) String userId,
            @PathVariable UUID requestId) {
        return JavaAnalysisResponse.from(service.find(userId, requestId));
    }

    @PatchMapping("/{requestId}/suggestions/{suggestionId}")
    @Operation(summary = "Accept or reject a suggested correction",
            description = "Only for COMPLETED analyses. Returns the whole analysis with the updated correctedCode.")
    public JavaAnalysisResponse decide(
            @RequestHeader(USER_ID_HEADER) @NotBlank @Size(max = 128) String userId,
            @PathVariable UUID requestId,
            @PathVariable UUID suggestionId,
            @Valid @RequestBody DecisionRequest body) {
        return JavaAnalysisResponse.from(service.decide(userId, requestId, suggestionId, body.userAction()));
    }

    @PostMapping("/{requestId}/rerun")
    @Operation(summary = "Re-run a failed analysis", description = "Only for FAILED analyses. Returns 202 with status QUEUED.")
    public ResponseEntity<JavaAnalysisResponse> rerun(
            @RequestHeader(USER_ID_HEADER) @NotBlank @Size(max = 128) String userId,
            @PathVariable UUID requestId) {
        return accepted(service.rerun(userId, requestId));
    }

    private static ResponseEntity<JavaAnalysisResponse> accepted(JavaAnalysisRequest request) {
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/java-analyses/{requestId}").buildAndExpand(request.getRequestId()).toUri();
        return ResponseEntity.accepted().location(location).body(JavaAnalysisResponse.from(request));
    }
}

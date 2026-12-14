package com.owlinsight.owlinsight_java_language_service.pl.controllers;

import com.owlinsight.owlinsight_java_language_service.bll.services.JavaAnalysisService;
import com.owlinsight.owlinsight_java_language_service.bll.services.JavaVersionCatalog;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.InvalidStateTransitionException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(JavaAnalysisController.class)
class JavaAnalysisControllerTest {
    private static final UUID REQUEST_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID DIAGNOSTIC_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SUGGESTION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final String CODE = "class A { int x = 5 }";
    private static final int AT = CODE.indexOf("5") + 1;
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JavaAnalysisService service;

    @MockitoBean
    private JavaVersionCatalog versions;

    private static JavaAnalysisRequest completed(UserAction action) {
        CorrectionSuggestion suggestion = CorrectionSuggestion.restore(SUGGESTION_ID, DIAGNOSTIC_ID, REQUEST_ID,
                AT, AT, "", ";", "A field declaration ends with ';'.",
                List.of(new JavaReference("JLS", "8.3. Field Declarations", "https://example/jls-8#8.3", "excerpt")),
                action, NOW, action == UserAction.PENDING ? null : NOW);
        JavaDiagnostic diagnostic = JavaDiagnostic.restore(DIAGNOSTIC_ID, REQUEST_ID, "compiler.err.expected",
                DiagnosticCategory.SYNTAX, DiagnosticSeverity.ERROR, "';' expected", AT, AT, 1, AT + 1,
                Map.of(), suggestion);
        return JavaAnalysisRequest.restore(REQUEST_ID, "user-1", null, null, new JavaVersion(21), BuildSystem.NONE,
                SourceCode.of(CODE), AnalysisStatus.COMPLETED, null, NOW, NOW, CorrectionCheck.PASSED,
                List.of(diagnostic));
    }

    private static JavaAnalysisRequest queued() {
        return JavaAnalysisRequest.restore(REQUEST_ID, "user-1", null, null, new JavaVersion(17), BuildSystem.MAVEN,
                SourceCode.of(CODE), AnalysisStatus.QUEUED, null, NOW, null, null, List.of());
    }

    @Test
    void submitReturnsAcceptedWithLocation() throws Exception {
        when(service.submit(eq("user-1"), eq(CODE), eq("17"), eq(BuildSystem.MAVEN), isNull(), isNull()))
                .thenReturn(queued());

        mvc.perform(post("/api/java-analyses").header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceCode\":\"" + CODE + "\",\"javaVersion\":\"17\",\"buildSystem\":\"MAVEN\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/api/java-analyses/" + REQUEST_ID))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.javaVersion").value("17"));
    }

    @Test
    void completedAnalysisShowsDiagnosticsSuggestionsAndReferences() throws Exception {
        when(service.find("user-1", REQUEST_ID)).thenReturn(completed(UserAction.PENDING));

        mvc.perform(get("/api/java-analyses/{id}", REQUEST_ID).header("X-User-Id", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.pendingSuggestions").value(1))
                .andExpect(jsonPath("$.correctedCode").value(CODE))
                .andExpect(jsonPath("$.correctionCheck").value("PASSED"))
                .andExpect(jsonPath("$.diagnostics[0].message").value("';' expected"))
                .andExpect(jsonPath("$.diagnostics[0].lineNumber").value(1))
                .andExpect(jsonPath("$.diagnostics[0].suggestion.suggestedText").value(";"))
                .andExpect(jsonPath("$.diagnostics[0].suggestion.references[0].title").value("8.3. Field Declarations"));
    }

    @Test
    void acceptingReturnsCorrectedCode() throws Exception {
        when(service.decide("user-1", REQUEST_ID, SUGGESTION_ID, UserAction.ACCEPTED))
                .thenReturn(completed(UserAction.ACCEPTED));

        mvc.perform(patch("/api/java-analyses/{r}/suggestions/{s}", REQUEST_ID, SUGGESTION_ID)
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userAction\":\"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correctedCode").value("class A { int x = 5; }"))
                .andExpect(jsonPath("$.diagnostics[0].suggestion.userAction").value("ACCEPTED"));
    }

    @Test
    void deciding_before_completion_is_a_conflict() throws Exception {
        when(service.decide(anyString(), any(), any(), any()))
                .thenThrow(new InvalidStateTransitionException("Cannot decide on suggestions of an analysis that is PROCESSING"));

        mvc.perform(patch("/api/java-analyses/{r}/suggestions/{s}", REQUEST_ID, SUGGESTION_ID)
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userAction\":\"REJECTED\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE));
    }

    @Test
    void rerunReturnsAccepted() throws Exception {
        when(service.rerun("user-1", REQUEST_ID)).thenReturn(queued());

        mvc.perform(post("/api/java-analyses/{r}/rerun", REQUEST_ID).header("X-User-Id", "user-1"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    void listsJavaVersionsForTheLanguageProfile() throws Exception {
        when(versions.supported()).thenReturn(List.of(new JavaVersion(17), new JavaVersion(21)));
        when(versions.defaultVersion()).thenReturn(new JavaVersion(21));

        mvc.perform(get("/api/java-analyses/java-versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supported[1]").value("21"))
                .andExpect(jsonPath("$.defaultVersion").value("21"));
    }

    @Test
    void invalidBodiesAreRejectedBeforeTheService() throws Exception {
        mvc.perform(post("/api/java-analyses").header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sourceCode\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sourceCode").value("sourceCode must not be blank"));
        mvc.perform(post("/api/java-analyses").header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sourceCode\":\"x\",\"javaVersion\":\"latest\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.javaVersion").exists());
        mvc.perform(post("/api/java-analyses")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sourceCode\":\"x\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void unknownAnalysisIsNotFound() throws Exception {
        when(service.find(anyString(), eq(REQUEST_ID))).thenThrow(new ResourceNotFoundException("Analysis not found"));

        mvc.perform(get("/api/java-analyses/{id}", REQUEST_ID).header("X-User-Id", "user-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource not found"));
    }
}

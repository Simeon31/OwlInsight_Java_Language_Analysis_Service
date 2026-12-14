package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.InvalidStateTransitionException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JavaAnalysisRequestTest {
    static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    // line 3 lacks ';' after "5" (offset 43); line 4 has "Sytem" twice nearby to test locating
    static final String CODE = """
            public class A {
              void m() {
                int x = 5
                Sytem.out.println(x);
              }
            }
            """;
    static final int SEMICOLON_AT = CODE.indexOf("5") + 1;

    static JavaAnalysisRequest queued() {
        return JavaAnalysisRequest.submit("user-1", SourceCode.of(CODE), new JavaVersion(21), BuildSystem.MAVEN,
                null, null, NOW);
    }

    static DetectedDiagnostic detected(int start, int end, int line, String message) {
        return new DetectedDiagnostic("compiler.err.expected", DiagnosticCategory.SYNTAX, DiagnosticSeverity.ERROR,
                message, start, end, line, 1, Map.of("tool", "javac"));
    }

    static JavaAnalysisRequest processingWithSemicolonError() {
        JavaAnalysisRequest request = queued();
        request.start();
        request.recordDiagnostics(List.of(detected(SEMICOLON_AT, SEMICOLON_AT, 3, "';' expected")));
        return request;
    }

    static ProposedCorrection proposal(JavaDiagnostic diagnostic, String original, String suggested) {
        return new ProposedCorrection(diagnostic.getDiagnosticId(), original, suggested, "Statements end with ';'.",
                List.of(new JavaReference("JLS", "14.4", "https://example/jls#14.4", "excerpt")));
    }

    @Test
    void followsTheLifecycle() {
        JavaAnalysisRequest request = queued();
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.QUEUED);

        request.start();
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.PROCESSING);

        request.complete(List.of(), NOW);
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(request.getCompletedAt()).isEqualTo(NOW);
        assertThat(request.correctedCode()).isEqualTo(CODE);
    }

    @Test
    void insertionGoesExactlyWhereJavacReportedIt() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        JavaDiagnostic diagnostic = request.getDiagnostics().getFirst();

        request.complete(List.of(proposal(diagnostic, "", ";")), NOW);
        CorrectionSuggestion suggestion = request.getSuggestions().getFirst();
        assertThat(suggestion.isInsertion()).isTrue();
        assertThat(suggestion.getUserAction()).isEqualTo(UserAction.PENDING);
        assertThat(request.correctedCode()).isEqualTo(CODE); // nothing applied before the user accepts

        request.decide(suggestion.getSuggestionId(), UserAction.ACCEPTED, NOW);
        assertThat(request.correctedCode()).contains("int x = 5;\n");
    }

    @Test
    void replacementIsLocatedNearTheDiagnostic() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        JavaDiagnostic diagnostic = request.getDiagnostics().getFirst();

        request.complete(List.of(proposal(diagnostic, "int x = 5", "int x = 5;")), NOW);

        CorrectionSuggestion suggestion = request.getSuggestions().getFirst();
        assertThat(CODE.substring(suggestion.getStartOffset(), suggestion.getEndOffset())).isEqualTo("int x = 5");
    }

    @Test
    void dropsProposalsThatCannotBeAppliedSafely() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        JavaDiagnostic diagnostic = request.getDiagnostics().getFirst();

        request.complete(List.of(
                proposal(diagnostic, "public class A", "public class B"), // line 1: too far from line 3
                proposal(diagnostic, "not in the code", "x"),
                proposal(diagnostic, "5", "5"),                           // no change
                new ProposedCorrection(UUID.randomUUID(), "", ";", "unknown diagnostic", List.of()),
                proposal(diagnostic, "", ";"),
                proposal(diagnostic, "x = 5", "x = 5;")), NOW);            // second fix for the same diagnostic

        assertThat(request.getSuggestions()).singleElement()
                .satisfies(s -> assertThat(s.getSuggestedText()).isEqualTo(";"));
    }

    @Test
    void conflictingSuggestionsOfDifferentDiagnosticsAreNotBothKept() {
        JavaAnalysisRequest request = queued();
        request.start();
        List<JavaDiagnostic> diagnostics = request.recordDiagnostics(List.of(
                detected(SEMICOLON_AT, SEMICOLON_AT, 3, "';' expected"),
                detected(SEMICOLON_AT, SEMICOLON_AT, 3, "another error at the same place")));

        request.complete(List.of(proposal(diagnostics.get(0), "", ";"), proposal(diagnostics.get(1), "", ")")), NOW);

        assertThat(request.getSuggestions()).hasSize(1);
    }

    @Test
    void rejectingAndUndoingRestoreTheOriginalCode() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        request.complete(List.of(proposal(request.getDiagnostics().getFirst(), "", ";")), NOW);
        UUID id = request.getSuggestions().getFirst().getSuggestionId();

        request.decide(id, UserAction.ACCEPTED, NOW);
        request.decide(id, UserAction.REJECTED, NOW);
        assertThat(request.correctedCode()).isEqualTo(CODE);
        assertThat(request.getSuggestions().getFirst().getDecidedAt()).isEqualTo(NOW);

        request.decide(id, UserAction.PENDING, NOW);
        assertThat(request.getSuggestions().getFirst().getDecidedAt()).isNull();
        assertThat(request.countPendingSuggestions()).isEqualTo(1);
    }

    @Test
    void appliesSeveralAcceptedSuggestionsTogether() {
        JavaAnalysisRequest request = queued();
        request.start();
        int sytem = CODE.indexOf("Sytem");
        List<JavaDiagnostic> diagnostics = request.recordDiagnostics(List.of(
                detected(SEMICOLON_AT, SEMICOLON_AT, 3, "';' expected"),
                detected(sytem, sytem + 5, 4, "illustrative error")));
        request.complete(List.of(proposal(diagnostics.get(0), "", ";"),
                proposal(diagnostics.get(1), "Sytem", "System")), NOW);

        request.getSuggestions().forEach(s -> request.decide(s.getSuggestionId(), UserAction.ACCEPTED, NOW));

        assertThat(request.correctedCode()).contains("int x = 5;\n").contains("System.out.println(x);");
    }

    @Test
    void fullyCorrectedCodeIgnoresTheUsersDecisions() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        request.complete(List.of(proposal(request.getDiagnostics().getFirst(), "", ";")), NOW);
        request.decide(request.getSuggestions().getFirst().getSuggestionId(), UserAction.REJECTED, NOW);

        assertThat(request.fullyCorrectedCode()).contains("int x = 5;\n");
        assertThat(request.correctedCode()).isEqualTo(CODE);
    }

    @Test
    void correctionCheckNeedsACompletedAnalysisWithSuggestions() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        assertThatThrownBy(() -> request.recordCorrectionCheck(CorrectionCheck.PASSED))
                .isInstanceOf(InvalidStateTransitionException.class);

        request.complete(List.of(), NOW);
        assertThatThrownBy(() -> request.recordCorrectionCheck(CorrectionCheck.PASSED))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void decisionsRequireACompletedAnalysis() {
        JavaAnalysisRequest request = processingWithSemicolonError();

        assertThatThrownBy(() -> request.decide(UUID.randomUUID(), UserAction.ACCEPTED, NOW))
                .isInstanceOf(InvalidStateTransitionException.class);

        request.complete(List.of(), NOW);
        assertThatThrownBy(() -> request.decide(UUID.randomUUID(), UserAction.ACCEPTED, NOW))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void failedRequestCanBeRerunAndStartsClean() {
        JavaAnalysisRequest request = processingWithSemicolonError();
        request.fail("model down", NOW);
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(request.getFailureReason()).isEqualTo("model down");
        assertThat(request.getDiagnostics()).isEmpty();

        request.requeue();
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.QUEUED);
        assertThat(request.getFailureReason()).isNull();

        request.start();
        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.PROCESSING);
    }

    @Test
    void onlyFailedRequestsCanBeRerunAndFinishedOnesCannotFail() {
        JavaAnalysisRequest request = queued();
        assertThatThrownBy(request::requeue).isInstanceOf(InvalidStateTransitionException.class);

        request.start();
        request.complete(List.of(), NOW);
        assertThatThrownBy(() -> request.fail("late", NOW)).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(request::start).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void rejectsDiagnosticsOutsideTheCode() {
        JavaAnalysisRequest request = queued();
        request.start();

        assertThatThrownBy(() -> request.recordDiagnostics(List.of(detected(0, CODE.length() + 1, 1, "x"))))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void isOwnedOnlyByItsUser() {
        assertThat(queued().isOwnedBy("user-1")).isTrue();
        assertThat(queued().isOwnedBy("user-2")).isFalse();
    }
}

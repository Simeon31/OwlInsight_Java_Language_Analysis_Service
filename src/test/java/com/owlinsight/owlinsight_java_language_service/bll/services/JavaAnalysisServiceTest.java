package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisDispatcher;
import com.owlinsight.owlinsight_java_language_service.bll.interfaces.CorrectionAdvisor;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AuditEventType;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.InvalidStateTransitionException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;
import com.owlinsight.owlinsight_java_language_service.domain.models.ModelVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.ProposedCorrection;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import com.owlinsight.owlinsight_java_language_service.infrastructure.compiler.JavacSyntaxChecker;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Use cases end to end with the real javac checker, an in-memory store, a fake advisor and a dispatcher
 * that runs the analysis immediately on the calling thread.
 */
class JavaAnalysisServiceTest {
    private static final String USER = "user-1";
    private static final String BROKEN = "public class A {\n  void m() {\n    int x = 5\n  }\n}\n";
    private static final String VALID = "public class A { }\n";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);

    private static final ModelVersion MODEL = new ModelVersion("test-model", "prompt-1");

    private final InMemoryJavaAnalysisStore store = new InMemoryJavaAnalysisStore();
    private final JavaVersionCatalog versions = new JavaVersionCatalog(List.of("8", "11", "17", "21"), "21", 21);
    private final AtomicInteger advisorCalls = new AtomicInteger();
    private CorrectionAdvisor advisor = (code, version, diagnostics) -> {
        advisorCalls.incrementAndGet();
        return diagnostics.stream().map(d -> new ProposedCorrection(d.getDiagnosticId(), "", ";",
                "A statement must end with a semicolon.",
                List.of(new JavaReference("JLS", "14.4", "https://example/jls", "excerpt")))).toList();
    };
    private boolean queueFull;

    private JavaAnalysisService service() {
        AnalysisProcessor processor = new AnalysisProcessor(store, new JavacSyntaxChecker(),
                (code, version, diagnostics) -> advisor.propose(code, version, diagnostics), MODEL, CLOCK, 15);
        AnalysisDispatcher dispatcher = requestId -> {
            if (queueFull) {
                throw new AnalysisUnavailableException("Too many analyses are running", null);
            }
            processor.process(requestId);
        };
        return new JavaAnalysisService(store, dispatcher, versions, CLOCK);
    }

    @Test
    void analysesCodeAndAppliesAcceptedCorrection() {
        JavaAnalysisService service = service();
        UUID id = service.submit(USER, BROKEN, "21", BuildSystem.NONE, null, null).getRequestId();

        JavaAnalysisRequest done = service.find(USER, id);
        assertThat(done.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(done.getDiagnostics()).singleElement()
                .satisfies(d -> assertThat(d.getMessage()).isEqualTo("';' expected"));
        UUID suggestionId = done.getSuggestions().getFirst().getSuggestionId();

        JavaAnalysisRequest accepted = service.decide(USER, id, suggestionId, UserAction.ACCEPTED);
        assertThat(accepted.correctedCode()).contains("int x = 5;");

        JavaAnalysisRequest rejected = service.decide(USER, id, suggestionId, UserAction.REJECTED);
        assertThat(rejected.correctedCode()).isEqualTo(BROKEN);
    }

    @Test
    void validCodeCompletesWithoutCallingTheModel() {
        JavaAnalysisRequest done = service().submit(USER, VALID, null, null, null, null);

        assertThat(done.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(done.getDiagnostics()).isEmpty();
        assertThat(done.getJavaVersion().feature()).isEqualTo(21); // the default
        assertThat(done.getCorrectionCheck()).isNull();
        assertThat(advisorCalls).hasValue(0);
    }

    @Test
    void checkPassesWhenTheCorrectionsFixTheCode() {
        JavaAnalysisRequest done = service().submit(USER, BROKEN, "21", null, null, null);

        assertThat(done.getCorrectionCheck()).isEqualTo(CorrectionCheck.PASSED);
    }

    @Test
    void checkReportsCorrectionsThatLeaveErrorsButKeepsThem() {
        advisor = insert(")");
        JavaAnalysisRequest done = service().submit(USER, BROKEN, "21", null, null, null);

        assertThat(done.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(done.getCorrectionCheck()).isEqualTo(CorrectionCheck.ERRORS_REMAIN);
        assertThat(done.getSuggestions()).hasSize(1);
    }

    @Test
    void checkUsesTheRequestedJavaVersion() {
        advisor = insert("; var t = \"\"\"\n      text\"\"\";"); // text blocks need Java 15

        assertThat(service().submit(USER, BROKEN, "21", null, null, null).getCorrectionCheck())
                .isEqualTo(CorrectionCheck.PASSED);
        assertThat(service().submit(USER, BROKEN, "11", null, null, null).getCorrectionCheck())
                .isEqualTo(CorrectionCheck.ERRORS_REMAIN);
    }

    @Test
    void analysisCompletesWhenTheCorrectionsCannotBeChecked() {
        advisor = insert(";" + " ".repeat(SourceCode.MAX_LENGTH)); // the corrected code exceeds the size limit
        JavaAnalysisRequest done = service().submit(USER, BROKEN, "21", null, null, null);

        assertThat(done.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(done.getSuggestions()).hasSize(1);
        assertThat(done.getCorrectionCheck()).isNull();
    }

    private static CorrectionAdvisor insert(String text) {
        return (code, version, diagnostics) -> diagnostics.stream()
                .map(d -> new ProposedCorrection(d.getDiagnosticId(), "", text, "why", List.of())).toList();
    }

    @Test
    void modelFailureMarksTheRequestFailedAndRerunRecovers() {
        advisor = (code, version, diagnostics) -> {
            throw new AnalysisUnavailableException("The language model could not explain the errors", null);
        };
        JavaAnalysisService service = service();
        UUID id = service.submit(USER, BROKEN, "17", BuildSystem.GRADLE, null, null).getRequestId();

        JavaAnalysisRequest failed = service.find(USER, id);
        assertThat(failed.getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(failed.getFailureReason()).startsWith("The language model could not explain the errors")
                .endsWith("Please re-run the analysis.");

        advisor = (code, version, diagnostics) -> List.of();
        JavaAnalysisRequest rerun = service.rerun(USER, id);
        assertThat(rerun.getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
        assertThat(rerun.getDiagnostics()).hasSize(1);
        assertThat(rerun.getFailureReason()).isNull();
    }

    @Test
    void storeFailureDuringAnalysisMarksTheRequestFailedInsteadOfLeavingItRunning() {
        store.failNextSaveOf = AnalysisStatus.PROCESSING;
        JavaAnalysisService service = service();
        UUID id = service.submit(USER, BROKEN, "21", BuildSystem.NONE, null, null).getRequestId();

        JavaAnalysisRequest failed = service.find(USER, id);
        assertThat(failed.getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(failed.getFailureReason()).endsWith("Please re-run the analysis.");
        assertThat(service.rerun(USER, id).getStatus()).isEqualTo(AnalysisStatus.COMPLETED);
    }

    @Test
    void fullQueueFailsTheRequestInsteadOfLosingIt() {
        queueFull = true;
        JavaAnalysisRequest request = service().submit(USER, BROKEN, "21", null, null, null);

        assertThat(request.getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(store.byId).containsKey(request.getRequestId());
    }

    @Test
    void auditLogKeepsEveryDecisionAndTheModelUsed() {
        JavaAnalysisService service = service();
        JavaAnalysisRequest request = service.submit(USER, BROKEN, "21", null, null, null);
        UUID suggestionId = request.getSuggestions().getFirst().getSuggestionId();
        service.decide(USER, request.getRequestId(), suggestionId, UserAction.ACCEPTED);
        service.decide(USER, request.getRequestId(), suggestionId, UserAction.REJECTED);
        service.decide(USER, request.getRequestId(), suggestionId, UserAction.PENDING);

        assertThat(store.events)
                .extracting(AuditEvent::eventType, AuditEvent::suggestionId, AuditEvent::oldValue, AuditEvent::newValue)
                .containsExactly(
                        tuple(AuditEventType.ANALYSIS_SUBMITTED, null, null, "QUEUED"),
                        tuple(AuditEventType.ANALYSIS_COMPLETED, null, "PROCESSING", "COMPLETED"),
                        tuple(AuditEventType.SUGGESTION_DECIDED, suggestionId, "PENDING", "ACCEPTED"),
                        tuple(AuditEventType.SUGGESTION_DECIDED, suggestionId, "ACCEPTED", "REJECTED"),
                        tuple(AuditEventType.SUGGESTION_DECIDED, suggestionId, "REJECTED", "PENDING"));
        assertThat(store.events).allSatisfy(event -> {
            assertThat(event.userId()).isEqualTo(USER);
            assertThat(event.analysisId()).isEqualTo(request.getRequestId());
            assertThat(event.occurredAt()).isEqualTo(CLOCK.instant());
        });
        assertThat(store.events.get(1).model()).isEqualTo("test-model");
        assertThat(store.events.get(1).promptVersion()).isEqualTo("prompt-1");
    }

    @Test
    void auditLogNamesNoModelWhenNoneWasAsked() {
        service().submit(USER, VALID, "21", null, null, null);

        assertThat(store.events.getLast().eventType()).isEqualTo(AuditEventType.ANALYSIS_COMPLETED);
        assertThat(store.events.getLast().model()).isNull();
    }

    @Test
    void auditLogKeepsTheFailureReasonAfterARerun() {
        advisor = (code, version, diagnostics) -> {
            throw new AnalysisUnavailableException("The language model could not explain the errors", null);
        };
        JavaAnalysisService service = service();
        UUID id = service.submit(USER, BROKEN, "21", null, null, null).getRequestId();
        advisor = (code, version, diagnostics) -> List.of();
        service.rerun(USER, id);

        assertThat(store.events).extracting(AuditEvent::eventType, AuditEvent::oldValue, AuditEvent::newValue)
                .containsExactly(
                        tuple(AuditEventType.ANALYSIS_SUBMITTED, null, "QUEUED"),
                        tuple(AuditEventType.ANALYSIS_FAILED, "PROCESSING", "FAILED"),
                        tuple(AuditEventType.ANALYSIS_RERUN, "FAILED", "QUEUED"),
                        tuple(AuditEventType.ANALYSIS_COMPLETED, "PROCESSING", "COMPLETED"));
        assertThat(store.events.get(1).detail()).startsWith("The language model could not explain the errors");
    }

    @Test
    void refusedActionsAreNotAudited() {
        JavaAnalysisService service = service();
        JavaAnalysisRequest request = service.submit(USER, BROKEN, "21", null, null, null);
        int before = store.events.size();

        assertThatThrownBy(() -> service.decide(USER, request.getRequestId(), UUID.randomUUID(), UserAction.ACCEPTED))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.rerun(USER, request.getRequestId()))
                .isInstanceOf(InvalidStateTransitionException.class);
        assertThat(store.events).hasSize(before);
    }

    @Test
    void rejectsUnsupportedJavaVersions() {
        assertThatThrownBy(() -> service().submit(USER, VALID, "25", null, null, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("not supported");
    }

    @Test
    void anotherUserCannotSeeDecideOrRerun() {
        JavaAnalysisService service = service();
        JavaAnalysisRequest request = service.submit(USER, BROKEN, "21", null, null, null);
        UUID id = request.getRequestId();
        UUID suggestionId = request.getSuggestions().getFirst().getSuggestionId();

        assertThatThrownBy(() -> service.find("intruder", id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.decide("intruder", id, suggestionId, UserAction.ACCEPTED))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.rerun("intruder", id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void completedAnalysisCannotBeRerun() {
        JavaAnalysisService service = service();
        UUID id = service.submit(USER, VALID, "21", null, null, null).getRequestId();

        assertThatThrownBy(() -> service.rerun(USER, id)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void recoveryFailsAnalysesInterruptedByARestart() {
        JavaAnalysisRequest stuck = JavaAnalysisRequest.submit(USER,
                SourceCode.of(VALID),
                versions.defaultVersion(), null, null, null, CLOCK.instant());
        store.save(stuck);

        InMemoryAnalysisLeases leases = new InMemoryAnalysisLeases();
        UnfinishedAnalysisRecovery recovery = new UnfinishedAnalysisRecovery(store, leases, CLOCK);
        new ActiveAnalyses(leases, CLOCK).started(stuck.getRequestId());
        recovery.failAbandonedAnalyses();
        recovery.failAbandonedAnalyses();
        assertThat(stuck.getStatus()).as("running in another instance").isEqualTo(AnalysisStatus.QUEUED);

        leases.untilById.put(stuck.getRequestId(), CLOCK.instant()); // expired: that instance is gone
        recovery.failAbandonedAnalyses();
        assertThat(stuck.getStatus()).as("only suspected so far").isEqualTo(AnalysisStatus.QUEUED);
        recovery.failAbandonedAnalyses();

        assertThat(store.byId.get(stuck.getRequestId()).getStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(store.events).singleElement().satisfies(event -> {
            assertThat(event.eventType()).isEqualTo(AuditEventType.ANALYSIS_FAILED);
            assertThat(event.oldValue()).isEqualTo("QUEUED");
            assertThat(event.detail()).contains("interrupted by a service restart");
        });
    }
}

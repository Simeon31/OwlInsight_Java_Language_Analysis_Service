package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.CorrectionAdvisor;
import com.owlinsight.owlinsight_java_language_service.bll.interfaces.SyntaxChecker;
import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.ModelVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.ProposedCorrection;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Runs one analysis: javac finds the syntax errors, then the advisor explains them and proposes
 * corrections, and javac checks the code with those corrections applied. Code without errors completes without calling the model. Any failure marks the
 * request FAILED with a message the user can act on; nothing is thrown to the caller.
 */
@Service
public class AnalysisProcessor {
    private static final Logger log = LoggerFactory.getLogger(AnalysisProcessor.class);

    private final JavaAnalysisStore store;
    private final SyntaxChecker syntaxChecker;
    private final CorrectionAdvisor advisor;
    private final ModelVersion modelVersion;
    private final Clock clock;
    private final int maxExplainedDiagnostics;

    public AnalysisProcessor(JavaAnalysisStore store, SyntaxChecker syntaxChecker, CorrectionAdvisor advisor,
                             ModelVersion modelVersion, Clock clock,
                             @Value("${java-analysis.max-explained-diagnostics:15}") int maxExplainedDiagnostics) {
        this.store = store;
        this.syntaxChecker = syntaxChecker;
        this.advisor = advisor;
        this.modelVersion = modelVersion;
        this.clock = clock;
        this.maxExplainedDiagnostics = maxExplainedDiagnostics;
    }

    public void process(UUID requestId) {
        JavaAnalysisRequest request = store.findById(requestId).orElse(null);
        if (request == null) {
            log.warn("Analysis {} disappeared before it could run", requestId);
            return;
        }
        if (request.getStatus() != AnalysisStatus.QUEUED) {
            log.warn("Analysis {} is {} and will not run again", requestId, request.getStatus());
            return;
        }
        try {
            request.start();
            store.save(request);
            List<JavaDiagnostic> diagnostics = request.recordDiagnostics(
                    syntaxChecker.check(request.getSourceCode(), request.getJavaVersion()));
            List<ProposedCorrection> proposals = diagnostics.isEmpty() ? List.of()
                    : advisor.propose(request.getSourceCode(), request.getJavaVersion(),
                    diagnostics.stream().limit(maxExplainedDiagnostics).toList());
            request.complete(proposals, clock.instant());
            checkCorrections(request);
            store.save(request, AuditEvent.completed(request, diagnostics.isEmpty() ? null : modelVersion));
            log.info("Analysis {} completed: {} diagnostics, {} suggestions, correction check {}", requestId,
                    diagnostics.size(), request.getSuggestions().size(), request.getCorrectionCheck());
        } catch (AnalysisUnavailableException exception) {
            log.error("Analysis {} failed", requestId, exception);
            markFailed(requestId, exception.getMessage() + ". Please re-run the analysis.");
        } catch (RuntimeException exception) {
            log.error("Analysis {} failed unexpectedly", requestId, exception);
            markFailed(requestId, "The analysis failed unexpectedly. Please re-run the analysis.");
        }
    }

    /**
     * Runs the syntax checker on the code with every suggestion applied: the model is only asked for valid
     * code, so this is what tells the user whether its corrections work. A failing check is recorded, not
     * hidden, because fixing one error can reveal another. If the check itself cannot run (e.g. the
     * corrected code exceeds the size limit), the analysis still completes, without a result for it.
     */
    private void checkCorrections(JavaAnalysisRequest request) {
        if (request.getSuggestions().isEmpty()) {
            return;
        }
        try {
            boolean errorsRemain = syntaxChecker
                    .check(SourceCode.of(request.fullyCorrectedCode()), request.getJavaVersion()).stream()
                    .anyMatch(problem -> problem.severity() == DiagnosticSeverity.ERROR);
            request.recordCorrectionCheck(errorsRemain ? CorrectionCheck.ERRORS_REMAIN : CorrectionCheck.PASSED);
        } catch (RuntimeException exception) {
            log.warn("The corrections of analysis {} could not be checked", request.getRequestId(), exception);
        }
    }

    /**
     * Stores the failure on a fresh copy of the request: the in-memory one may already be COMPLETED
     * (when only its final save failed) and may hold partial results. Without this, a failed save would
     * leave the request QUEUED or PROCESSING and the user would wait forever instead of seeing a re-run option.
     * If the store itself is down, the request is failed on the next startup ({@link UnfinishedAnalysisRecovery}).
     */
    private void markFailed(UUID requestId, String reason) {
        try {
            store.findById(requestId)
                    .filter(stored -> !stored.getStatus().isFinished())
                    .ifPresent(stored -> {
                        AnalysisStatus previous = stored.getStatus();
                        stored.fail(reason, clock.instant());
                        store.save(stored, AuditEvent.failed(stored, previous));
                    });
        } catch (RuntimeException exception) {
            log.error("Could not record the failure of analysis {}", requestId, exception);
        }
    }
}

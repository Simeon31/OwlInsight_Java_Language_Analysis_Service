package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisDispatcher;
import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.CorrectionSuggestion;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisSummary;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The user-facing use cases: submit code, follow the analysis, decide on suggestions, re-run.
 * This class coordinates; the rules live in {@link JavaAnalysisRequest}. The analysis itself runs in
 * the background ({@link AnalysisProcessor}), because explaining errors with a local model takes a while.
 */
@Service
public class JavaAnalysisService {
    private static final int MAX_RECENT = 50;

    private final JavaAnalysisStore store;
    private final AnalysisDispatcher dispatcher;
    private final JavaVersionCatalog versions;
    private final Clock clock;

    public JavaAnalysisService(JavaAnalysisStore store, AnalysisDispatcher dispatcher,
                               JavaVersionCatalog versions, Clock clock) {
        this.store = store;
        this.dispatcher = dispatcher;
        this.versions = versions;
        this.clock = clock;
    }

    /** Stores the code as a QUEUED request and starts analysing it in the background. */
    public JavaAnalysisRequest submit(String userId, String code, String javaVersion, BuildSystem buildSystem,
                                      UUID analysisId, UUID inputVersionId) {
        JavaAnalysisRequest request = JavaAnalysisRequest.submit(userId, SourceCode.of(code),
                versions.resolve(javaVersion), buildSystem, analysisId, inputVersionId, clock.instant());
        return dispatch(store.save(request, AuditEvent.submitted(request)));
    }

    public JavaAnalysisRequest find(String userId, UUID requestId) {
        return requireRequest(userId, requestId);
    }

    public List<JavaAnalysisSummary> recent(String userId, int limit) {
        return store.findRecentByUser(userId, Math.max(1, Math.min(limit, MAX_RECENT)));
    }

    /**
     * Records the user's decision on one suggestion. Decisions can be changed;
     * PENDING undoes a previous decision.
     */
    public JavaAnalysisRequest decide(String userId, UUID requestId, UUID suggestionId, UserAction action) {
        JavaAnalysisRequest request = requireRequest(userId, requestId);
        Instant now = clock.instant();
        UserAction previous = request.getSuggestions().stream()
                .filter(s -> s.getSuggestionId().equals(suggestionId))
                .map(CorrectionSuggestion::getUserAction)
                .findFirst().orElse(null); // an unknown suggestion is rejected by decide
        CorrectionSuggestion decided = request.decide(suggestionId, action, now);
        store.saveDecision(decided, AuditEvent.decided(request, decided, previous, now));
        return request;
    }

    /** Queues a failed analysis again. */
    public JavaAnalysisRequest rerun(String userId, UUID requestId) {
        JavaAnalysisRequest request = requireRequest(userId, requestId);
        request.requeue();
        return dispatch(store.save(request, AuditEvent.rerun(request, clock.instant())));
    }

    private JavaAnalysisRequest dispatch(JavaAnalysisRequest request) {
        try {
            dispatcher.dispatch(request.getRequestId());
            return request;
        } catch (AnalysisUnavailableException exception) {
            // Keep the request so the user sees why it failed and can re-run it later
            AnalysisStatus previous = request.getStatus();
            request.fail(exception.getMessage(), clock.instant());
            return store.save(request, AuditEvent.failed(request, previous));
        }
    }

    // Unknown IDs and IDs owned by another user both yield 404, so callers cannot probe for other users' data.
    private JavaAnalysisRequest requireRequest(String userId, UUID requestId) {
        return store.findByIdForUser(requestId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Analysis not found: " + requestId));
    }
}

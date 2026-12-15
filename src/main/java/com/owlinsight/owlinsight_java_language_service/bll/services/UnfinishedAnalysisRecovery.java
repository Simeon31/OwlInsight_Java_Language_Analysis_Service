package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/**
 * Background work does not survive a restart. Requests still QUEUED or PROCESSING at startup are
 * marked FAILED, so their users see an error and can re-run them instead of waiting forever.
 */
@Component
public class UnfinishedAnalysisRecovery {
    private static final Logger log = LoggerFactory.getLogger(UnfinishedAnalysisRecovery.class);

    private final JavaAnalysisStore store;
    private final Clock clock;

    public UnfinishedAnalysisRecovery(JavaAnalysisStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedAnalyses() {
        for (UUID requestId : store.findUnfinished()) {
            store.findById(requestId).ifPresent(request -> fail(request));
        }
    }

    private void fail(JavaAnalysisRequest request) {
        AnalysisStatus previous = request.getStatus();
        request.fail("The analysis was interrupted by a service restart. Please re-run it.", clock.instant());
        store.save(request, AuditEvent.failed(request, previous));
        log.warn("Marked interrupted analysis {} as failed", request.getRequestId());
    }
}

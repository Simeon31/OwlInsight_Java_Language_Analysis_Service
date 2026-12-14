package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisLeases;
import com.owlinsight.owlinsight_java_language_service.dal.interfaces.JavaAnalysisStore;
import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.models.AuditEvent;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaAnalysisRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Background work does not survive a crash or restart. Unfinished requests that no running instance takes care
 * of any more (see {@link ActiveAnalyses}) are marked FAILED, so their users see an error and can re-run them
 * instead of waiting forever. Requests of other instances are left alone, so several can run side by side,
 * for example while a new version replaces the old one.
 */
@Component
public class UnfinishedAnalysisRecovery {
    private static final Logger log = LoggerFactory.getLogger(UnfinishedAnalysisRecovery.class);

    private final JavaAnalysisStore store;
    private final AnalysisLeases leases;
    private final Clock clock;
    private Set<UUID> suspects = Set.of();

    public UnfinishedAnalysisRecovery(JavaAnalysisStore store, AnalysisLeases leases, Clock clock) {
        this.store = store;
        this.leases = leases;
        this.clock = clock;
    }

    /**
     * Fails requests only when they had no lease in the previous check either: a new request is stored a
     * moment before it gets its lease.
     */
    @Scheduled(fixedDelay = 30_000)
    public synchronized void failAbandonedAnalyses() {
        List<UUID> unfinished = store.findUnfinished();
        Set<UUID> withoutLease = new HashSet<>(unfinished);
        if (!unfinished.isEmpty()) {
            withoutLease.removeAll(leases.findLive(unfinished, clock.instant()));
        }
        Set<UUID> abandoned = new HashSet<>(withoutLease);
        abandoned.retainAll(suspects);
        for (UUID requestId : abandoned) {
            store.findById(requestId).filter(request -> !request.getStatus().isFinished()).ifPresent(this::fail);
        }
        withoutLease.removeAll(abandoned);
        suspects = withoutLease;
    }

    private void fail(JavaAnalysisRequest request) {
        AnalysisStatus previous = request.getStatus();
        request.fail("The analysis was interrupted by a service restart. Please re-run it.", clock.instant());
        store.save(request, AuditEvent.failed(request, previous));
        log.warn("Marked abandoned analysis {} as failed", request.getRequestId());
    }
}

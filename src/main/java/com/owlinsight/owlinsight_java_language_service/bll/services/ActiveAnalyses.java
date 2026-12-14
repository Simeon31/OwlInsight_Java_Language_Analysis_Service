package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisLeases;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The analyses queued or running in this instance. Keeps their leases alive, so that no other instance
 * mistakes them for abandoned ones ({@link UnfinishedAnalysisRecovery}).
 */
@Component
public class ActiveAnalyses {
    static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    private static final Logger log = LoggerFactory.getLogger(ActiveAnalyses.class);

    private final AnalysisLeases leases;
    private final Clock clock;
    // Counted, because a failed analysis can be re-run before its first run has cleaned up
    private final Map<UUID, Integer> active = new ConcurrentHashMap<>();

    public ActiveAnalyses(AnalysisLeases leases, Clock clock) {
        this.leases = leases;
        this.clock = clock;
    }

    public void started(UUID analysisId) {
        active.merge(analysisId, 1, Integer::sum);
        renew(List.of(analysisId));
    }

    public void finished(UUID analysisId) {
        if (active.computeIfPresent(analysisId, (id, runs) -> runs > 1 ? runs - 1 : null) != null) {
            return;
        }
        try {
            leases.release(analysisId);
        } catch (RuntimeException exception) {
            log.warn("Could not release the lease of analysis {}; it will expire", analysisId, exception);
        }
    }

    @Scheduled(fixedDelay = 20_000)
    public void renewLeases() {
        if (!active.isEmpty()) {
            renew(List.copyOf(active.keySet()));
        }
    }

    private void renew(Collection<UUID> analysisIds) {
        try {
            leases.renew(analysisIds, clock.instant().plus(LEASE_DURATION));
        } catch (RuntimeException exception) {
            log.warn("Could not renew the leases of {} analyses; trying again shortly", analysisIds.size(), exception);
        }
    }
}

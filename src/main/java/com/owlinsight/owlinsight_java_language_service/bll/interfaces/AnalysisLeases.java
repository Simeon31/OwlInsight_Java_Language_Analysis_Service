package com.owlinsight.owlinsight_java_language_service.bll.interfaces;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Records which analyses some running instance is taking care of. An instance renews the leases of its queued
 * and running analyses; when it crashes or is replaced, they expire and the analyses count as abandoned.
 */
public interface AnalysisLeases {
    /** Creates or extends the leases. */
    void renew(Collection<UUID> analysisIds, Instant until);

    /** Those of the given analyses that have a lease running past {@code now}. */
    Set<UUID> findLive(Collection<UUID> analysisIds, Instant now);

    void release(UUID analysisId);
}

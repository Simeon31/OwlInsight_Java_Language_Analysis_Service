package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisLeases;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

class InMemoryAnalysisLeases implements AnalysisLeases {
    final Map<UUID, Instant> untilById = new LinkedHashMap<>();

    @Override
    public void renew(Collection<UUID> analysisIds, Instant until) {
        analysisIds.forEach(id -> untilById.put(id, until));
    }

    @Override
    public Set<UUID> findLive(Collection<UUID> analysisIds, Instant now) {
        return analysisIds.stream()
                .filter(id -> untilById.containsKey(id) && untilById.get(id).isAfter(now))
                .collect(Collectors.toSet());
    }

    @Override
    public void release(UUID analysisId) {
        untilById.remove(analysisId);
    }
}

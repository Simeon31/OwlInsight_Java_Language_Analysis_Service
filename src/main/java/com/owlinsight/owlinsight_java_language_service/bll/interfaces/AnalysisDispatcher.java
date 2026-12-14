package com.owlinsight.owlinsight_java_language_service.bll.interfaces;

import java.util.UUID;

/** Runs a queued analysis in the background. */
public interface AnalysisDispatcher {
    /**
     * @throws com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException if the work queue is full
     */
    void dispatch(UUID requestId);
}

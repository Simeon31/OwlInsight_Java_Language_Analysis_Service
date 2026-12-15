package com.owlinsight.owlinsight_java_language_service.infrastructure.async;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisDispatcher;
import com.owlinsight.owlinsight_java_language_service.bll.services.ActiveAnalyses;
import com.owlinsight.owlinsight_java_language_service.bll.services.AnalysisProcessor;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Runs analyses on the {@code analysisExecutor} thread pool. */
@Component
public class ExecutorAnalysisDispatcher implements AnalysisDispatcher {
    private final TaskExecutor executor;
    private final AnalysisProcessor processor;
    private final ActiveAnalyses activeAnalyses;

    public ExecutorAnalysisDispatcher(@Qualifier("analysisExecutor") TaskExecutor executor, AnalysisProcessor processor,
                                      ActiveAnalyses activeAnalyses) {
        this.executor = executor;
        this.processor = processor;
        this.activeAnalyses = activeAnalyses;
    }

    @Override
    public void dispatch(UUID requestId) {
        activeAnalyses.started(requestId);
        try {
            executor.execute(() -> run(requestId));
        } catch (TaskRejectedException exception) {
            activeAnalyses.finished(requestId);
            throw new AnalysisUnavailableException("Too many analyses are running. Please re-run in a moment", exception);
        }
    }

    private void run(UUID requestId) {
        try {
            processor.process(requestId);
        } finally {
            activeAnalyses.finished(requestId);
        }
    }
}

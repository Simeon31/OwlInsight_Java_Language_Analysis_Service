package com.owlinsight.owlinsight_java_language_service.infrastructure.async;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.AnalysisDispatcher;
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

    public ExecutorAnalysisDispatcher(@Qualifier("analysisExecutor") TaskExecutor executor, AnalysisProcessor processor) {
        this.executor = executor;
        this.processor = processor;
    }

    @Override
    public void dispatch(UUID requestId) {
        try {
            executor.execute(() -> processor.process(requestId));
        } catch (TaskRejectedException exception) {
            throw new AnalysisUnavailableException("Too many analyses are running. Please re-run in a moment", exception);
        }
    }
}

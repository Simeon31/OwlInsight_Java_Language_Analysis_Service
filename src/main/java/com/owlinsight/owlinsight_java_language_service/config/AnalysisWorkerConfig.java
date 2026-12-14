package com.owlinsight.owlinsight_java_language_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Thread pool for background analyses. Small on purpose: every analysis may call the local model,
 * which handles few requests at a time. When the queue is full, new requests fail with a re-run option.
 */
@Configuration
@EnableScheduling // lease renewal and recovery of abandoned analyses
public class AnalysisWorkerConfig {
    @Bean(destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor analysisExecutor(@Value("${java-analysis.worker.threads:2}") int threads,
                                                   @Value("${java-analysis.worker.queue-capacity:50}") int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("java-analysis-");
        executor.initialize();
        return executor;
    }
}

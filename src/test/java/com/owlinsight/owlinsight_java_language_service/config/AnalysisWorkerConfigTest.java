package com.owlinsight.owlinsight_java_language_service.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class AnalysisWorkerConfigTest {
    @Test
    void shutdownWaitsForTheRunningAnalysis() throws Exception {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(AnalysisWorkerConfig.class);
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean completed = new AtomicBoolean();
        context.getBean("analysisExecutor", ThreadPoolTaskExecutor.class).execute(() -> {
            started.countDown();
            try {
                Thread.sleep(500);
                completed.set(true);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        started.await();

        context.close();

        assertThat(completed).isTrue();
    }
}

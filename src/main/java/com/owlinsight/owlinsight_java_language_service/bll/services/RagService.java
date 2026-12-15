package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.KnowledgeBase;
import com.owlinsight.owlinsight_java_language_service.bll.interfaces.KnowledgeBase.IngestionReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * Ingests the Java documentation on startup when {@code rag.ingest-on-startup} is true. Safe to leave
 * enabled: unchanged pages are skipped.
 */
@Service
@ConditionalOnProperty(name = "rag.ingest-on-startup", havingValue = "true")
public class RagService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private final KnowledgeBase knowledgeBase;

    public RagService(KnowledgeBase knowledgeBase) {
        this.knowledgeBase = knowledgeBase;
    }

    public IngestionReport ingest() throws IOException {
        return knowledgeBase.ingest();
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        IngestionReport report = ingest();
        log.info("Java documentation: {} of {} pages (re-)ingested, {} segments stored",
                report.ingestedPages(), report.pages().size(), report.totalSegments());
    }
}

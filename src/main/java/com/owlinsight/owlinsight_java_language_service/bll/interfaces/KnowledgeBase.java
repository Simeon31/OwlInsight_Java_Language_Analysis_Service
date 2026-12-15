package com.owlinsight.owlinsight_java_language_service.bll.interfaces;

import java.io.IOException;
import java.util.List;

public interface KnowledgeBase {
    /**
     * Ingests the configured Java documentation into the vector store. Idempotent per page: a page whose
     * content has not changed since it was last fully ingested is skipped.
     */
    IngestionReport ingest() throws IOException;

    record IngestionReport(List<PageReport> pages) {
        public int ingestedPages() {
            return (int) pages.stream().filter(page -> !page.skipped()).count();
        }

        public int totalSegments() {
            return pages.stream().mapToInt(PageReport::segments).sum();
        }
    }

    record PageReport(String url, boolean skipped, String sha256, int segments) {
    }
}

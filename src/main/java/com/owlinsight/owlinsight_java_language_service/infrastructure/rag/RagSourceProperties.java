package com.owlinsight.owlinsight_java_language_service.infrastructure.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * The documentation ingested into the knowledge base ({@code rag.sources} in application.yml).
 *
 * @param sources groups of pages that share a name (shown to users as the reference source)
 *                and the CSS selector of their main content
 */
@ConfigurationProperties(prefix = "rag")
public record RagSourceProperties(List<Source> sources) {
    public RagSourceProperties {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    public record Source(String name, String contentSelector, List<String> urls) {
        public Source {
            urls = urls == null ? List.of() : List.copyOf(urls);
            contentSelector = contentSelector == null || contentSelector.isBlank() ? "body" : contentSelector;
        }
    }
}

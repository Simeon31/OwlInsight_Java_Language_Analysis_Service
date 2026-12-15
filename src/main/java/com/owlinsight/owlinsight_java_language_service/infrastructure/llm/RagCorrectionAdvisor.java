package com.owlinsight.owlinsight_java_language_service.infrastructure.llm;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.CorrectionAdvisor;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaReference;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.ProposedCorrection;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import com.owlinsight.owlinsight_java_language_service.infrastructure.llm.JavaCorrectionResult.Correction;
import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.JavaDocsRetriever;
import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.JavaDocsRetriever.Excerpt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/**
 * RAG-backed {@link CorrectionAdvisor}. Per analysis:
 * <ol>
 *   <li>the documentation is searched once per diagnostic, with the compiler message and the offending line;</li>
 *   <li>the model explains every diagnostic and proposes a correction, with the best excerpts in its prompt;</li>
 *   <li>each correction's {@code languageRule} is looked up in the documentation and the best passages
 *       become its references (rule names match the documentation better than compiler messages do).
 *       Corrections without a rule fall back to the passages found for their diagnostic.</li>
 * </ol>
 */
@Component
public class RagCorrectionAdvisor implements CorrectionAdvisor {
    private static final Logger log = LoggerFactory.getLogger(RagCorrectionAdvisor.class);
    private static final int MAX_LINE_IN_QUERY = 200;
    private static final String MARKER = "<<HERE>>";

    private final JavaSyntaxAssistant assistant;
    private final JavaDocsRetriever retriever;
    private final int excerptsPerDiagnostic;
    private final int maxPromptExcerpts;
    private final int referencesPerSuggestion;

    public RagCorrectionAdvisor(JavaSyntaxAssistant assistant,
                                JavaDocsRetriever retriever,
                                @Value("${rag.retrieval.excerpts-per-diagnostic:2}") int excerptsPerDiagnostic,
                                @Value("${rag.retrieval.max-prompt-excerpts:8}") int maxPromptExcerpts,
                                @Value("${rag.retrieval.references-per-suggestion:2}") int referencesPerSuggestion) {
        this.assistant = assistant;
        this.retriever = retriever;
        this.excerptsPerDiagnostic = excerptsPerDiagnostic;
        this.maxPromptExcerpts = maxPromptExcerpts;
        this.referencesPerSuggestion = referencesPerSuggestion;
    }

    @Override
    public List<ProposedCorrection> propose(SourceCode code, JavaVersion javaVersion, List<JavaDiagnostic> diagnostics) {
        if (diagnostics.isEmpty()) {
            return List.of();
        }
        List<List<Excerpt>> perDiagnostic = searchDocs(diagnostics.stream().map(d -> query(code, d)).toList(),
                excerptsPerDiagnostic);
        List<Excerpt> promptExcerpts = bestDistinct(perDiagnostic, maxPromptExcerpts);
        log.info("{} diagnostics -> {} documentation excerpts", diagnostics.size(), promptExcerpts.size());

        JavaCorrectionResult result = callModel(() -> assistant.propose(javaVersion.release(),
                formatExcerpts(promptExcerpts), formatDiagnostics(code, diagnostics), code.numbered()));
        if (result == null || result.corrections() == null) {
            return List.of();
        }
        List<Correction> corrections = result.corrections().stream()
                .filter(Objects::nonNull)
                .filter(c -> c.diagnostic() >= 1 && c.diagnostic() <= diagnostics.size())
                .toList();

        List<List<Excerpt>> references = new ArrayList<>(corrections.stream()
                .map(c -> perDiagnostic.get(c.diagnostic() - 1)).toList());
        List<Integer> withRule = IntStream.range(0, corrections.size())
                .filter(i -> hasText(corrections.get(i).languageRule()))
                .boxed().toList();
        List<List<Excerpt>> ruleMatches = searchDocs(
                withRule.stream().map(i -> "Java " + corrections.get(i).languageRule().strip()).toList(),
                referencesPerSuggestion);
        for (int k = 0; k < withRule.size(); k++) {
            if (!ruleMatches.get(k).isEmpty()) {
                references.set(withRule.get(k), ruleMatches.get(k));
            }
        }

        return IntStream.range(0, corrections.size())
                .mapToObj(i -> toProposal(corrections.get(i), diagnostics.get(corrections.get(i).diagnostic() - 1),
                        references.get(i)))
                .toList();
    }

    /** The compiler message plus the offending line: the message alone ("';' expected") is too generic. */
    static String query(SourceCode code, JavaDiagnostic diagnostic) {
        String line = code.line(diagnostic.getLineNumber()).strip();
        if (line.length() > MAX_LINE_IN_QUERY) {
            line = line.substring(0, MAX_LINE_IN_QUERY);
        }
        return "Java syntax: " + diagnostic.getMessage().lines().findFirst().orElse("") + " in: " + line;
    }

    /** Numbered diagnostics, each with its line and a marker at the reported position. */
    static String formatDiagnostics(SourceCode code, List<JavaDiagnostic> diagnostics) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < diagnostics.size(); i++) {
            JavaDiagnostic d = diagnostics.get(i);
            int lineStart = code.lineStart(d.getLineNumber());
            int lineEnd = code.lineEnd(d.getLineNumber());
            int at = Math.max(lineStart, Math.min(d.getStartOffset(), lineEnd));
            String marked = code.text().substring(lineStart, at) + MARKER + code.text().substring(at, lineEnd);
            text.append('[').append(i + 1).append("] line ").append(d.getLineNumber())
                    .append(", column ").append(d.getColumnNumber()).append(": ")
                    .append(d.getMessage().replace('\n', ' ')).append(" (").append(d.getCode()).append(")\n")
                    .append("    ").append(marked).append('\n');
        }
        return text.toString();
    }

    private List<List<Excerpt>> searchDocs(List<String> queries, int maxResults) {
        try {
            return retriever.search(queries, maxResults);
        } catch (RuntimeException exception) {
            throw new AnalysisUnavailableException("The Java documentation knowledge base could not be queried", exception);
        }
    }

    private static <T> T callModel(Supplier<T> call) {
        try {
            return call.get();
        } catch (RuntimeException exception) {
            throw new AnalysisUnavailableException("The language model could not explain the errors", exception);
        }
    }

    /** Merges the per-diagnostic results, keeping each excerpt once with its best score, best first. */
    static List<Excerpt> bestDistinct(List<List<Excerpt>> perQuery, int limit) {
        Map<String, Excerpt> best = new LinkedHashMap<>();
        perQuery.stream().flatMap(List::stream)
                .forEach(excerpt -> best.merge(excerpt.text(), excerpt, (a, b) -> a.score() >= b.score() ? a : b));
        return best.values().stream()
                .sorted(Comparator.comparingDouble(Excerpt::score).reversed())
                .limit(limit)
                .toList();
    }

    private static String formatExcerpts(List<Excerpt> excerpts) {
        if (excerpts.isEmpty()) {
            return "(no relevant excerpts were found; rely on the Java Language Specification as you know it)";
        }
        return String.join("\n\n", IntStream.range(0, excerpts.size())
                .mapToObj(i -> "[" + (i + 1) + "] (" + excerpts.get(i).source() + ") " + excerpts.get(i).text())
                .toList());
    }

    private static ProposedCorrection toProposal(Correction correction, JavaDiagnostic diagnostic, List<Excerpt> excerpts) {
        return new ProposedCorrection(
                diagnostic.getDiagnosticId(),
                correction.originalText(),
                correction.suggestedText(),
                correction.explanation(),
                excerpts.stream()
                        .map(e -> new JavaReference(e.source(), e.title(), e.url(), e.text()))
                        .toList());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

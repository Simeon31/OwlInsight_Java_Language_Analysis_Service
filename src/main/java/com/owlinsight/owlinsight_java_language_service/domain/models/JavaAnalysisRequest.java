package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.enums.AnalysisStatus;
import com.owlinsight.owlinsight_java_language_service.domain.enums.BuildSystem;
import com.owlinsight.owlinsight_java_language_service.domain.enums.CorrectionCheck;
import com.owlinsight.owlinsight_java_language_service.domain.enums.UserAction;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.InvalidStateTransitionException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import lombok.AccessLevel;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.require;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireNonNull;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * Aggregate root: a user's request to analyse a piece of Java code, with the diagnostics found in it
 * and the corrections suggested for them.
 *
 * <pre>
 *   submit -> QUEUED --start--> PROCESSING --complete--> COMPLETED (user decides on suggestions)
 *                ^                  |
 *                +----requeue---- FAILED <--fail-- (also from QUEUED)
 * </pre>
 *
 * The source code never changes. Accepted suggestions are applied on the fly by {@link #correctedCode()},
 * so rejecting or undoing a decision restores the original text exactly.
 */
@Getter
public class JavaAnalysisRequest {
    private static final Logger log = LoggerFactory.getLogger(JavaAnalysisRequest.class);
    private static final int MAX_FAILURE_REASON_LENGTH = 500;

    private final UUID requestId;
    private final String userId;
    private final UUID analysisId;      // external: the analysis in the Analysis service, if any
    private final UUID inputVersionId;  // external: the input version in the Analysis service, if any
    private final JavaVersion javaVersion;
    private final BuildSystem buildSystem;
    private final SourceCode sourceCode;
    private final Instant createdAt;
    private AnalysisStatus status;
    private String failureReason;
    private Instant completedAt;
    private CorrectionCheck correctionCheck; // null if there was nothing to check or the check could not run
    @Getter(AccessLevel.NONE)
    private final List<JavaDiagnostic> diagnostics;

    private JavaAnalysisRequest(UUID requestId, String userId, UUID analysisId, UUID inputVersionId,
                                JavaVersion javaVersion, BuildSystem buildSystem, SourceCode sourceCode,
                                AnalysisStatus status, String failureReason, Instant createdAt,
                                Instant completedAt, CorrectionCheck correctionCheck,
                                List<JavaDiagnostic> diagnostics) {
        this.requestId = requireNonNull(requestId, "requestId");
        this.userId = requireText(userId, "userId");
        this.analysisId = analysisId;
        this.inputVersionId = inputVersionId;
        this.javaVersion = requireNonNull(javaVersion, "javaVersion");
        this.buildSystem = buildSystem == null ? BuildSystem.NONE : buildSystem;
        this.sourceCode = requireNonNull(sourceCode, "sourceCode");
        this.status = requireNonNull(status, "status");
        this.failureReason = failureReason;
        this.createdAt = requireNonNull(createdAt, "createdAt");
        this.completedAt = completedAt;
        this.correctionCheck = correctionCheck;
        this.diagnostics = new ArrayList<>(diagnostics == null ? List.of() : diagnostics);
        this.diagnostics.forEach(this::requireOwnDiagnostic);
        this.diagnostics.sort(JavaDiagnostic.BY_POSITION);
    }

    /** A new, QUEUED request. */
    public static JavaAnalysisRequest submit(String userId, SourceCode sourceCode, JavaVersion javaVersion,
                                             BuildSystem buildSystem, UUID analysisId, UUID inputVersionId,
                                             Instant now) {
        return new JavaAnalysisRequest(UUID.randomUUID(), userId, analysisId, inputVersionId, javaVersion,
                buildSystem, sourceCode, AnalysisStatus.QUEUED, null, now, null, null, List.of());
    }

    /** Rebuilds a stored request with its diagnostics (and their suggestions). */
    public static JavaAnalysisRequest restore(UUID requestId, String userId, UUID analysisId, UUID inputVersionId,
                                              JavaVersion javaVersion, BuildSystem buildSystem, SourceCode sourceCode,
                                              AnalysisStatus status, String failureReason, Instant createdAt,
                                              Instant completedAt, CorrectionCheck correctionCheck,
                                              List<JavaDiagnostic> diagnostics) {
        return new JavaAnalysisRequest(requestId, userId, analysisId, inputVersionId, javaVersion, buildSystem,
                sourceCode, status, failureReason, createdAt, completedAt, correctionCheck, diagnostics);
    }

    // ---- lifecycle -------------------------------------------------------------------------------------

    /** Picks the request up for processing. Results of an earlier, failed run are discarded. */
    public void start() {
        requireStatus(AnalysisStatus.QUEUED, "start");
        status = AnalysisStatus.PROCESSING;
        failureReason = null;
        completedAt = null;
        diagnostics.clear();
    }

    /**
     * Records the problems the syntax checker found. Diagnostics must lie inside the code.
     *
     * @return the recorded diagnostics, ordered by position, with their new ids
     */
    public List<JavaDiagnostic> recordDiagnostics(List<DetectedDiagnostic> detected) {
        requireStatus(AnalysisStatus.PROCESSING, "record diagnostics for");
        require(diagnostics.isEmpty(), "Diagnostics were already recorded");
        for (DetectedDiagnostic problem : detected) {
            require(problem.endOffset() <= sourceCode.length(), "Diagnostic lies outside the code: " + problem);
            diagnostics.add(JavaDiagnostic.record(requestId, problem));
        }
        diagnostics.sort(JavaDiagnostic.BY_POSITION);
        return getDiagnostics();
    }

    /**
     * Attaches the proposed corrections to their diagnostics and completes the request. Every
     * suggestion starts PENDING. Proposals that cannot be applied safely are dropped: unknown
     * diagnostics, a further proposal for an already corrected diagnostic, no actual change, a span that is not
     * near the diagnostic, or a span that conflicts with an earlier suggestion. This guarantees that
     * any combination of accepted suggestions can be applied together.
     */
    public void complete(List<ProposedCorrection> proposals, Instant now) {
        requireStatus(AnalysisStatus.PROCESSING, "complete");
        Map<UUID, JavaDiagnostic> byId = diagnostics.stream()
                .collect(Collectors.toMap(JavaDiagnostic::getDiagnosticId, Function.identity()));
        List<CorrectionSuggestion> located = new ArrayList<>();
        Set<UUID> corrected = new HashSet<>();
        for (ProposedCorrection proposal : proposals) {
            JavaDiagnostic diagnostic = byId.get(proposal.diagnosticId());
            if (diagnostic == null || !proposal.changesCode() || corrected.contains(diagnostic.getDiagnosticId())) {
                log.debug("Dropping unusable proposal: {}", proposal);
                continue;
            }
            Optional<Integer> start = locate(proposal, diagnostic, located);
            if (start.isEmpty()) {
                log.debug("Dropping proposal whose span is not near its diagnostic or conflicts: {}", proposal);
                continue;
            }
            CorrectionSuggestion suggestion = CorrectionSuggestion.propose(requestId, proposal, start.get(), now);
            diagnostic.attach(suggestion);
            located.add(suggestion);
            corrected.add(diagnostic.getDiagnosticId());
        }
        status = AnalysisStatus.COMPLETED;
        completedAt = requireNonNull(now, "now");
    }

    /** Records what the syntax checker said about {@link #fullyCorrectedCode()}. */
    public void recordCorrectionCheck(CorrectionCheck result) {
        requireStatus(AnalysisStatus.COMPLETED, "record the correction check of");
        require(!getSuggestions().isEmpty(), "There are no corrections to check");
        correctionCheck = requireNonNull(result, "correctionCheck");
    }

    /** Marks the request as failed. Partial results are discarded; the user can re-run it. */
    public void fail(String reason, Instant now) {
        require(!status.isFinished(), "Only a queued or running analysis can fail");
        String text = reason == null || reason.isBlank() ? "The analysis failed" : reason.strip();
        failureReason = text.length() > MAX_FAILURE_REASON_LENGTH
                ? text.substring(0, MAX_FAILURE_REASON_LENGTH) + "..." : text;
        status = AnalysisStatus.FAILED;
        completedAt = requireNonNull(now, "now");
        diagnostics.clear();
    }

    /** Queues a failed request again (re-run). */
    public void requeue() {
        requireStatus(AnalysisStatus.FAILED, "re-run");
        status = AnalysisStatus.QUEUED;
        failureReason = null;
        completedAt = null;
    }

    // ---- user decisions ----------------------------------------------------------------------------------

    /**
     * Records the user's decision on one suggestion. Decisions can be changed; PENDING undoes one.
     *
     * @return the decided suggestion
     */
    public CorrectionSuggestion decide(UUID suggestionId, UserAction action, Instant now) {
        requireStatus(AnalysisStatus.COMPLETED, "decide on suggestions of");
        CorrectionSuggestion suggestion = getSuggestions().stream()
                .filter(s -> s.getSuggestionId().equals(suggestionId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Suggestion not found: " + suggestionId));
        suggestion.decide(action, now);
        return suggestion;
    }

    /**
     * The source code with every ACCEPTED suggestion applied. Suggestions never conflict, so applying
     * them from the end of the code backwards keeps earlier offsets valid.
     */
    public String correctedCode() {
        return apply(CorrectionSuggestion::isAccepted);
    }

    /** The source code with every suggestion applied, whatever the user decided. */
    public String fullyCorrectedCode() {
        return apply(suggestion -> true);
    }

    private String apply(Predicate<CorrectionSuggestion> selected) {
        StringBuilder code = new StringBuilder(sourceCode.text());
        getSuggestions().stream()
                .filter(selected)
                .sorted(CorrectionSuggestion.APPLY_ORDER)
                .forEach(s -> s.applyTo(code));
        return code.toString();
    }

    // ---- queries -----------------------------------------------------------------------------------------

    public boolean isOwnedBy(String user) {
        return userId.equals(user);
    }

    public List<JavaDiagnostic> getDiagnostics() {
        return List.copyOf(diagnostics);
    }

    /** All suggestions, ordered by the position of their diagnostic. */
    public List<CorrectionSuggestion> getSuggestions() {
        return diagnostics.stream().flatMap(d -> d.suggestion().stream()).toList();
    }

    public long countPendingSuggestions() {
        return getSuggestions().stream().filter(s -> s.getUserAction() == UserAction.PENDING).count();
    }

    // ---- internals ---------------------------------------------------------------------------------------

    /**
     * Where the proposal applies. An insertion goes exactly at the diagnostic's position (javac reports
     * e.g. a missing ';' right after the previous token). A replacement must be found on the diagnostic's
     * line or the lines next to it; of several occurrences the one closest to the diagnostic wins.
     */
    private Optional<Integer> locate(ProposedCorrection proposal, JavaDiagnostic diagnostic,
                                     List<CorrectionSuggestion> taken) {
        if (proposal.isInsertion()) {
            int at = diagnostic.getStartOffset();
            return taken.stream().anyMatch(s -> s.conflictsWith(at, at)) ? Optional.empty() : Optional.of(at);
        }
        String span = proposal.originalText();
        int line = diagnostic.getLineNumber();
        int windowStart = sourceCode.lineStart(line - 1);
        int windowEnd = sourceCode.lineEnd(line + 1);
        String code = sourceCode.text();
        List<Integer> candidates = new ArrayList<>();
        for (int index = code.indexOf(span, windowStart);
             index >= 0 && index + span.length() <= windowEnd;
             index = code.indexOf(span, index + 1)) {
            int start = index;
            int end = index + span.length();
            if (taken.stream().noneMatch(s -> s.conflictsWith(start, end))) {
                candidates.add(start);
            }
        }
        int anchor = diagnostic.getStartOffset();
        return candidates.stream().min(Comparator.comparingInt(start -> distance(start, start + span.length(), anchor)));
    }

    private static int distance(int start, int end, int position) {
        if (position < start) {
            return start - position;
        }
        return position > end ? position - end : 0;
    }

    private void requireStatus(AnalysisStatus expected, String operation) {
        if (status != expected) {
            throw new InvalidStateTransitionException(
                    "Cannot " + operation + " an analysis that is " + status + " (it must be " + expected + ")");
        }
    }

    private void requireOwnDiagnostic(JavaDiagnostic diagnostic) {
        require(diagnostic.getRequestId().equals(requestId), "Every diagnostic must belong to the request");
    }
}

package com.owlinsight.owlinsight_java_language_service.domain.models;

import java.util.ArrayList;
import java.util.List;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.require;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * The submitted Java source text. Knows its lines, so offsets (as javac and the client use them:
 * character indexes into the text) can be turned into lines and back. Immutable.
 */
public final class SourceCode {
    public static final int MAX_LENGTH = 20_000;

    private final String text;
    private final int[] lineStarts;

    private SourceCode(String text) {
        this.text = requireText(text, "sourceCode");
        require(text.length() <= MAX_LENGTH, "sourceCode must be at most " + MAX_LENGTH + " characters");
        this.lineStarts = computeLineStarts(text);
    }

    public static SourceCode of(String text) {
        return new SourceCode(text);
    }

    public String text() {
        return text;
    }

    public int length() {
        return text.length();
    }

    public int lineCount() {
        return lineStarts.length;
    }

    /** The 1-based line containing {@code offset}. An offset at the very end belongs to the last line. */
    public int lineOf(int offset) {
        require(offset >= 0 && offset <= text.length(), "offset out of range: " + offset);
        int low = 0;
        int high = lineStarts.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (lineStarts[middle] <= offset) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low + 1;
    }

    /** Offset of the first character of a 1-based line. */
    public int lineStart(int line) {
        return lineStarts[clampLine(line) - 1];
    }

    /** Offset just past the last character of a 1-based line, before its line terminator. */
    public int lineEnd(int line) {
        int clamped = clampLine(line);
        int end = clamped < lineStarts.length ? lineStarts[clamped] : text.length();
        while (end > lineStarts[clamped - 1] && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return end;
    }

    public String line(int line) {
        return text.substring(lineStart(line), lineEnd(line));
    }

    /** The code with right-aligned line numbers, as shown to the language model. */
    public String numbered() {
        int width = Integer.toString(lineCount()).length();
        StringBuilder listing = new StringBuilder();
        for (int line = 1; line <= lineCount(); line++) {
            listing.append(String.format("%" + width + "d | ", line)).append(line(line)).append('\n');
        }
        return listing.toString();
    }

    private int clampLine(int line) {
        return Math.max(1, Math.min(line, lineStarts.length));
    }

    private static int[] computeLineStarts(String text) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || (c == '\r' && (i + 1 >= text.length() || text.charAt(i + 1) != '\n'))) {
                starts.add(i + 1);
            }
        }
        return starts.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SourceCode code && code.text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }
}

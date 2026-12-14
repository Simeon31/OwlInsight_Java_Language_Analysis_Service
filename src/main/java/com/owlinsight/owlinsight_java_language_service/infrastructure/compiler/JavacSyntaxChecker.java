package com.owlinsight.owlinsight_java_language_service.infrastructure.compiler;

import com.owlinsight.owlinsight_java_language_service.bll.interfaces.SyntaxChecker;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException;
import com.owlinsight.owlinsight_java_language_service.domain.models.DetectedDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import com.sun.source.util.JavacTask;
import org.springframework.stereotype.Component;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Syntax checking with the JDK's own compiler (javax.tools). Only the parse phase runs, so the result is
 * exactly the set of syntax errors javac reports for {@code --release N}, including constructs the chosen
 * release does not support (e.g. records on Java 8). Missing imports, types or methods are not reported:
 * those need the whole project and are not syntax errors.
 *
 * <p>Requires a JDK at runtime (a JRE has no compiler).
 */
@Component
public class JavacSyntaxChecker implements SyntaxChecker {
    private static final URI SOURCE_URI = URI.create("string:///Submitted.java");

    private final JavaCompiler compiler;

    public JavacSyntaxChecker() {
        this.compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("No Java compiler available: run the service on a JDK, not a JRE");
        }
    }

    @Override
    public List<DetectedDiagnostic> check(SourceCode code, JavaVersion javaVersion) {
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        // -Xlint:-options: no "source value 8 is obsolete" warnings, they are about our options, not the code
        List<String> options = List.of("--release", javaVersion.release(), "-proc:none", "-implicit:none", "-Xlint:-options");
        try (StandardJavaFileManager files = compiler.getStandardFileManager(collector, Locale.ENGLISH, StandardCharsets.UTF_8)) {
            JavacTask task = (JavacTask) compiler.getTask(Writer.nullWriter(), files, collector, options, null,
                    List.of(new StringSource(code.text())));
            task.setLocale(Locale.ENGLISH);
            task.parse();
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            throw new AnalysisUnavailableException("The Java compiler could not check the code", exception);
        }
        return collector.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() != Diagnostic.Kind.NOTE)
                // Diagnostics without a position concern the compiler setup, not the submitted code
                .filter(diagnostic -> diagnostic.getPosition() != Diagnostic.NOPOS)
                .map(diagnostic -> toDetected(diagnostic, code))
                .toList();
    }

    private static DetectedDiagnostic toDetected(Diagnostic<? extends JavaFileObject> diagnostic, SourceCode code) {
        int length = code.length();
        int position = clamp(diagnostic.getPosition(), length);
        int start = diagnostic.getStartPosition() == Diagnostic.NOPOS ? position : clamp(diagnostic.getStartPosition(), length);
        int end = diagnostic.getEndPosition() == Diagnostic.NOPOS ? start : clamp(diagnostic.getEndPosition(), length);
        if (end < start) {
            end = start;
        }
        int line = diagnostic.getLineNumber() > 0 ? (int) diagnostic.getLineNumber() : code.lineOf(start);
        int column = diagnostic.getColumnNumber() > 0 ? (int) diagnostic.getColumnNumber() : start - code.lineStart(line) + 1;
        String message = diagnostic.getMessage(Locale.ENGLISH);
        String key = diagnostic.getCode() == null ? "compiler.unknown" : diagnostic.getCode();

        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("tool", "javac");
        raw.put("kind", diagnostic.getKind().name());
        raw.put("code", key);
        raw.put("message", message == null ? "" : message);
        raw.put("position", diagnostic.getPosition());
        raw.put("startPosition", diagnostic.getStartPosition());
        raw.put("endPosition", diagnostic.getEndPosition());
        raw.put("lineNumber", diagnostic.getLineNumber());
        raw.put("columnNumber", diagnostic.getColumnNumber());

        return new DetectedDiagnostic(key, categorize(key), severity(diagnostic.getKind()),
                message == null || message.isBlank() ? key : message.strip(),
                start, end, line, column, raw);
    }

    /** javac reports unsupported language features as "feature ... not supported in -source N". */
    static DiagnosticCategory categorize(String code) {
        if (code.contains("feature.not.supported") || code.contains("preview") || code.contains("restricted.type")
                || code.contains("invalid.yield") || code.contains("var.not.allowed")) {
            return DiagnosticCategory.LANGUAGE_LEVEL;
        }
        return DiagnosticCategory.SYNTAX;
    }

    private static DiagnosticSeverity severity(Diagnostic.Kind kind) {
        return switch (kind) {
            case ERROR -> DiagnosticSeverity.ERROR;
            case WARNING, MANDATORY_WARNING -> DiagnosticSeverity.WARNING;
            default -> DiagnosticSeverity.INFO;
        };
    }

    private static int clamp(long position, int length) {
        return (int) Math.max(0, Math.min(position, length));
    }


    private static final class StringSource extends SimpleJavaFileObject {
        private final String code;

        StringSource(String code) {
            super(SOURCE_URI, Kind.SOURCE);
            this.code = code;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return code;
        }
    }
}

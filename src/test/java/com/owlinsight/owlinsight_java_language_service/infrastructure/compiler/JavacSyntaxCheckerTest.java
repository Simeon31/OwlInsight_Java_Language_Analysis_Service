package com.owlinsight.owlinsight_java_language_service.infrastructure.compiler;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.models.DetectedDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the real JDK compiler. */
class JavacSyntaxCheckerTest {
    private final JavacSyntaxChecker checker = new JavacSyntaxChecker();

    private List<DetectedDiagnostic> check(String code, int release) {
        return checker.check(SourceCode.of(code), new JavaVersion(release));
    }

    @Test
    void validCodeHasNoDiagnostics() {
        assertThat(check("public class A { void m() { int x = 5; } }", 21)).isEmpty();
    }

    @Test
    void reportsMissingSemicolonAtTheInsertionPoint() {
        String code = "public class A {\n  void m() {\n    int x = 5\n    System.out.println(x);\n  }\n}\n";

        assertThat(check(code, 21)).singleElement().satisfies(d -> {
            assertThat(d.code()).isEqualTo("compiler.err.expected");
            assertThat(d.message()).isEqualTo("';' expected");
            assertThat(d.category()).isEqualTo(DiagnosticCategory.SYNTAX);
            assertThat(d.severity()).isEqualTo(DiagnosticSeverity.ERROR);
            assertThat(d.startOffset()).isEqualTo(code.indexOf("5") + 1);
            assertThat(d.lineNumber()).isEqualTo(3);
            assertThat(d.columnNumber()).isEqualTo(14);
            assertThat(d.rawOutput()).containsEntry("tool", "javac").containsEntry("code", "compiler.err.expected");
        });
    }

    @Test
    void reportsFeaturesTheChosenReleaseDoesNotSupport() {
        String code = "public record Point(int x, int y) {}\n";

        assertThat(check(code, 21)).isEmpty();
        assertThat(check(code, 8)).singleElement().satisfies(d -> {
            assertThat(d.category()).isEqualTo(DiagnosticCategory.LANGUAGE_LEVEL);
            assertThat(d.message()).contains("records are not supported in -source 8");
        });
    }

    @Test
    void doesNotReportProblemsThatNeedTheWholeProject() {
        // Unknown types and missing imports are not syntax errors
        assertThat(check("public class A { UnknownType t = Missing.call(); }", 21)).isEmpty();
    }

    @Test
    void reportsUnclosedStringAndPrematureEnd() {
        assertThat(check("class A { String s = \"abc; }", 21))
                .extracting(DetectedDiagnostic::code).contains("compiler.err.unclosed.str.lit");
        assertThat(check("class A { void m() { }", 21))
                .extracting(DetectedDiagnostic::code).contains("compiler.err.premature.eof");
    }
}

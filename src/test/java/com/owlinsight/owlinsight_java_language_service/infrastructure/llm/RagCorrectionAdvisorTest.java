package com.owlinsight.owlinsight_java_language_service.infrastructure.llm;

import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticCategory;
import com.owlinsight.owlinsight_java_language_service.domain.enums.DiagnosticSeverity;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;
import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.JavaDocsRetriever.Excerpt;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RagCorrectionAdvisorTest {
    private static final SourceCode CODE = SourceCode.of("class A {\n  void m() {\n    int x = 5\n  }\n}\n");

    private static JavaDiagnostic semicolonExpected() {
        int at = CODE.text().indexOf("5") + 1;
        return JavaDiagnostic.restore(UUID.randomUUID(), UUID.randomUUID(), "compiler.err.expected",
                DiagnosticCategory.SYNTAX, DiagnosticSeverity.ERROR, "';' expected", at, at, 3, 14, Map.of(), null);
    }

    @Test
    void marksThePositionOfEachDiagnosticForTheModel() {
        assertThat(RagCorrectionAdvisor.formatDiagnostics(CODE, List.of(semicolonExpected())))
                .isEqualTo("[1] line 3, column 14: ';' expected (compiler.err.expected)\n        int x = 5<<HERE>>\n");
    }

    @Test
    void searchesWithTheMessageAndTheOffendingLine() {
        assertThat(RagCorrectionAdvisor.query(CODE, semicolonExpected()))
                .isEqualTo("Java syntax: ';' expected in: int x = 5");
    }

    @Test
    void mergesExcerptsKeepingTheBestScore() {
        Excerpt a = new Excerpt("A", 0.80, "JLS", "t", "u");
        Excerpt aBetter = new Excerpt("A", 0.90, "JLS", "t", "u");
        Excerpt b = new Excerpt("B", 0.85, "dev.java", "t", "u");

        assertThat(RagCorrectionAdvisor.bestDistinct(List.of(List.of(a, b), List.of(aBetter)), 5))
                .containsExactly(aBetter, b);
    }
}

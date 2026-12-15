package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SourceCodeAndVersionTest {

    @Test
    void mapsOffsetsToLinesWithAnyLineTerminator() {
        SourceCode code = SourceCode.of("ab\r\ncd\nef\rgh");

        assertThat(code.lineCount()).isEqualTo(4);
        assertThat(code.lineOf(0)).isEqualTo(1);
        assertThat(code.lineOf(4)).isEqualTo(2);
        assertThat(code.lineOf(code.length())).isEqualTo(4);
        assertThat(code.line(2)).isEqualTo("cd");
        assertThat(code.line(3)).isEqualTo("ef");
        assertThat(code.lineEnd(1)).isEqualTo(2);
        assertThat(code.lineStart(99)).isEqualTo(code.lineStart(4)); // clamped
    }

    @Test
    void numbersLinesForTheModel() {
        assertThat(SourceCode.of("a\nb").numbered()).isEqualTo("1 | a\n2 | b\n");
    }

    @Test
    void rejectsBlankOrOversizedCode() {
        assertThatThrownBy(() -> SourceCode.of("  ")).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> SourceCode.of("x".repeat(SourceCode.MAX_LENGTH + 1)))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void parsesJavaVersions() {
        assertThat(JavaVersion.parse("21").feature()).isEqualTo(21);
        assertThat(JavaVersion.parse(" 1.8 ").feature()).isEqualTo(8);
        assertThatThrownBy(() -> JavaVersion.parse("7")).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> JavaVersion.parse("latest")).isInstanceOf(DomainValidationException.class);
    }
}

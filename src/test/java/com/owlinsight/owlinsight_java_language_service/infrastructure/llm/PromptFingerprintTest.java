package com.owlinsight.owlinsight_java_language_service.infrastructure.llm;

import dev.langchain4j.service.SystemMessage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptFingerprintTest {
    interface Original {
        @SystemMessage("Explain the error.")
        String ask(String code);
    }

    interface Edited {
        @SystemMessage("Explain the error briefly.")
        String ask(String code);
    }

    @Test
    void changesOnlyWhenAPromptChanges() {
        assertThat(PromptFingerprint.of(Original.class)).hasSize(12).isEqualTo(PromptFingerprint.of(Original.class))
                .isNotEqualTo(PromptFingerprint.of(Edited.class));
    }
}

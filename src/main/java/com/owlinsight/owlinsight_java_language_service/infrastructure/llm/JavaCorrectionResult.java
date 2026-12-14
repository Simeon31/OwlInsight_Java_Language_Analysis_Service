package com.owlinsight.owlinsight_java_language_service.infrastructure.llm;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.langchain4j.model.output.structured.Description;

import java.util.List;

/**
 * Structured output of the language model. LangChain4j turns this record into a JSON schema that
 * Ollama enforces, so the answer can always be parsed.
 */
// @JsonProperty(required = true) is what LangChain4j reads to list a field under "required" in the schema;
// without it the model may legally omit fields (seen in the English service).
public record JavaCorrectionResult(
        @JsonProperty(required = true)
        @Description("One correction per compiler error that needs its own fix, in the order of the errors")
        List<Correction> corrections) {

    public record Correction(
            @JsonProperty(required = true)
            @Description("The number of the compiler error this corrects, e.g. 1")
            int diagnostic,
            @JsonProperty(required = true)
            @Description("The exact code to replace, copied character for character; empty to insert at <<HERE>>")
            String originalText,
            @JsonProperty(required = true)
            @Description("The replacement for originalText, or the characters to insert")
            String suggestedText,
            @JsonProperty(required = true)
            @Description("One to three sentences, addressed to the programmer, explaining the error and the fix")
            String explanation,
            @JsonProperty(required = true)
            @Description("The Java rule in specification terms, e.g. 'local variable declaration statement'")
            String languageRule) {
    }
}

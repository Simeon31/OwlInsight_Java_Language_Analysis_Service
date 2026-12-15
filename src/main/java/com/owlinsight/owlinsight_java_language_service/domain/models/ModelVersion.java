package com.owlinsight.owlinsight_java_language_service.domain.models;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * Which language model and which prompt produced a response.
 *
 * @param model         the configured model name, e.g. "qwen3.5:latest"
 * @param promptVersion changes whenever the prompt text changes
 */
public record ModelVersion(String model, String promptVersion) {
    public ModelVersion {
        requireText(model, "model");
        requireText(promptVersion, "promptVersion");
    }
}

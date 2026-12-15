package com.owlinsight.owlinsight_java_language_service.infrastructure.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;

/**
 * Derives a prompt version from the prompt templates of a LangChain4j AI service. It changes whenever a
 * template is edited, so nobody has to remember to raise a version number.
 */
public final class PromptFingerprint {
    private static final int LENGTH = 12;

    private PromptFingerprint() {
    }

    public static String of(Class<?> aiService) {
        StringBuilder prompts = new StringBuilder();
        Arrays.stream(aiService.getDeclaredMethods())
                .sorted(Comparator.comparing(Method::getName)) // reflection returns methods in no fixed order
                .forEach(method -> {
                    SystemMessage system = method.getAnnotation(SystemMessage.class);
                    UserMessage user = method.getAnnotation(UserMessage.class);
                    prompts.append(method.getName()).append('\n')
                            .append(system == null ? "" : String.join("\n", system.value())).append('\n')
                            .append(user == null ? "" : String.join("\n", user.value())).append('\n');
                });
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(prompts.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, LENGTH);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}

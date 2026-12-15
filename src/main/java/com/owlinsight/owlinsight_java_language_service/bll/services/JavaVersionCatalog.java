package com.owlinsight.owlinsight_java_language_service.bll.services;

import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The Java releases users can choose from (the "language profile"). javac only knows releases up to
 * its own, so configured releases newer than the running JDK are left out.
 */
@Component
public class JavaVersionCatalog {
    private final List<JavaVersion> supported;
    private final JavaVersion defaultVersion;

    // Two constructors (the other one is for tests), so Spring must be told which one to use
    @Autowired
    public JavaVersionCatalog(@Value("${java-analysis.supported-java-versions:8,11,17,21}") List<String> configured,
                              @Value("${java-analysis.default-java-version:21}") String defaultVersion) {
        this(configured, defaultVersion, Runtime.version().feature());
    }

    JavaVersionCatalog(List<String> configured, String defaultVersion, int runtimeFeature) {
        this.supported = configured.stream()
                .map(JavaVersion::parse)
                .filter(version -> version.feature() <= runtimeFeature)
                .distinct()
                .sorted()
                .toList();
        if (supported.isEmpty()) {
            throw new IllegalStateException("No configured Java version is supported by this JDK (" + runtimeFeature + ")");
        }
        JavaVersion preferred = JavaVersion.parse(defaultVersion);
        this.defaultVersion = supported.contains(preferred) ? preferred : supported.getLast();
    }

    public List<JavaVersion> supported() {
        return supported;
    }

    public JavaVersion defaultVersion() {
        return defaultVersion;
    }

    /** The requested release, or the default when none was chosen. Fails for unsupported releases. */
    public JavaVersion resolve(String requested) {
        if (requested == null || requested.isBlank()) {
            return defaultVersion;
        }
        JavaVersion version = JavaVersion.parse(requested);
        if (!supported.contains(version)) {
            throw new DomainValidationException("Java " + version + " is not supported. Choose one of " + supported);
        }
        return version;
    }
}

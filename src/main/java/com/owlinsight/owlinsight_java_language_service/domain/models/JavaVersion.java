package com.owlinsight.owlinsight_java_language_service.domain.models;

import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;

import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.require;
import static com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException.requireText;

/**
 * A Java SE feature release (8, 11, 17, 21...) the code is checked against. Accepts the legacy
 * "1.8" notation for Java 8. Whether this service supports a release is decided by the
 * {@code JavaVersionCatalog}, because it depends on the JDK the service runs on.
 */
public record JavaVersion(int feature) implements Comparable<JavaVersion> {
    public static final int OLDEST_SUPPORTED_BY_JAVAC = 8;

    public JavaVersion {
        require(feature >= OLDEST_SUPPORTED_BY_JAVAC,
                "javaVersion must be " + OLDEST_SUPPORTED_BY_JAVAC + " or later");
    }

    public static JavaVersion parse(String value) {
        String text = requireText(value, "javaVersion").strip();
        if (text.startsWith("1.")) {
            text = text.substring(2);
        }
        try {
            return new JavaVersion(Integer.parseInt(text));
        } catch (NumberFormatException exception) {
            throw new DomainValidationException("javaVersion must be a Java release number such as 21, not '" + value + "'");
        }
    }

    /** The value passed to {@code javac --release}. */
    public String release() {
        return Integer.toString(feature);
    }

    @Override
    public int compareTo(JavaVersion other) {
        return Integer.compare(feature, other.feature);
    }

    @Override
    public String toString() {
        return release();
    }
}

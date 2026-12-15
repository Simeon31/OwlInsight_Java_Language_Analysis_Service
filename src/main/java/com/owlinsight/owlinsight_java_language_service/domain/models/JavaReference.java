package com.owlinsight.owlinsight_java_language_service.domain.models;

/**
 * A passage of the official Java documentation that backs a suggestion.
 *
 * @param source  e.g. "Java Language Specification (SE 21)"
 * @param title   the section the excerpt comes from, e.g. "14.4. Local Variable Declarations"
 * @param url     link to that section
 */
public record JavaReference(String source, String title, String url, String excerpt) {
}

package com.owlinsight.owlinsight_java_language_service.pl.dtos;

import java.util.List;

/** The Java releases users can choose from, for the language profile selector. */
public record JavaVersionsResponse(List<String> supported, String defaultVersion) {
}

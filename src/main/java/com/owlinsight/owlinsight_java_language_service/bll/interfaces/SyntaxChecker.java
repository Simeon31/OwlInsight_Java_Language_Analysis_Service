package com.owlinsight.owlinsight_java_language_service.bll.interfaces;

import com.owlinsight.owlinsight_java_language_service.domain.models.DetectedDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;

import java.util.List;

/**
 * Finds the syntax errors in Java code, as the compiler for the given release sees them.
 * Deterministic: the same code and release always give the same diagnostics.
 */
public interface SyntaxChecker {
    List<DetectedDiagnostic> check(SourceCode code, JavaVersion javaVersion);
}

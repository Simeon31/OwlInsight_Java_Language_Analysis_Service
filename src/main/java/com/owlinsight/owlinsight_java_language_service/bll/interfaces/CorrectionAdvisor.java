package com.owlinsight.owlinsight_java_language_service.bll.interfaces;

import com.owlinsight.owlinsight_java_language_service.domain.models.JavaDiagnostic;
import com.owlinsight.owlinsight_java_language_service.domain.models.JavaVersion;
import com.owlinsight.owlinsight_java_language_service.domain.models.ProposedCorrection;
import com.owlinsight.owlinsight_java_language_service.domain.models.SourceCode;

import java.util.List;

/**
 * Explains diagnostics and proposes a correction for each, grounded in the official Java documentation.
 * Proposals may be incomplete or imprecise: the request decides which ones can be applied safely.
 *
 * @throws com.owlinsight.owlinsight_java_language_service.domain.exceptions.AnalysisUnavailableException if the model or knowledge base fails
 */
public interface CorrectionAdvisor {
    List<ProposedCorrection> propose(SourceCode code, JavaVersion javaVersion, List<JavaDiagnostic> diagnostics);
}

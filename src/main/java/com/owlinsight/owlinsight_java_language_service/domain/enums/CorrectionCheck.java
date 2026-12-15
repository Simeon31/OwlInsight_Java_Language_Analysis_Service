package com.owlinsight.owlinsight_java_language_service.domain.enums;

/**
 * What the syntax checker says about the code once every suggested correction is applied.
 * It covers syntax only, not whether the corrected code does what the user meant.
 */
public enum CorrectionCheck {
    /** The corrected code has no syntax errors. */
    PASSED,
    /**
     * Syntax errors are left: a correction is wrong or missing, or fixing one error revealed another
     * that the compiler could not see before.
     */
    ERRORS_REMAIN
}

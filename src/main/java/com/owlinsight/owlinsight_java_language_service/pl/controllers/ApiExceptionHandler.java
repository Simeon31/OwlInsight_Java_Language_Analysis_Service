package com.owlinsight.owlinsight_java_language_service.pl.controllers;

import com.owlinsight.owlinsight_java_language_service.domain.exceptions.DomainValidationException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.InvalidStateTransitionException;
import com.owlinsight.owlinsight_java_language_service.domain.exceptions.ResourceNotFoundException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders errors as RFC 7807 problem details (application/problem+json) so every consuming
 * service gets the same error shape. The base class covers Spring MVC errors such as validation
 * failures, a missing X-User-Id header, malformed JSON and invalid UUIDs (all 400).
 * Analysis failures are not HTTP errors: they are stored on the request (status FAILED) so the
 * client can show them and offer a re-run.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    // Both overrides add an "errors" map (field or header -> message) so clients can show what is wrong.

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return validationProblem(exception, exception.getBody(), errors, headers, status, request);
    }

    // Raised instead of the above when a handler has constraints on non-body parameters (e.g. X-User-Id).
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException exception,
                                                                            HttpHeaders headers, HttpStatusCode status,
                                                                            WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (ParameterValidationResult result : exception.getParameterValidationResults()) {
            if (result instanceof ParameterErrors parameterErrors) {
                parameterErrors.getFieldErrors()
                        .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
            } else {
                RequestHeader header = result.getMethodParameter().getParameterAnnotation(RequestHeader.class);
                String name = header != null ? header.value() : result.getMethodParameter().getParameterName();
                result.getResolvableErrors()
                        .forEach(error -> errors.putIfAbsent(name, error.getDefaultMessage()));
            }
        }
        return validationProblem(exception, exception.getBody(), errors, headers, status, request);
    }

    // Malformed JSON (unescaped newline or quote, trailing comma...) or an unknown enum value such as
    // userAction "MAYBE" or buildSystem "ANT". Spring's default detail is just "Failed to read request", so add the parser's reason.
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Request body is not valid JSON "
                + "for this endpoint: " + parserReason(exception));
        problem.setTitle("Malformed request body");
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    // The innermost cause's first line names the problem (e.g. an unescaped newline) without internals.
    private static String parserReason(Throwable exception) {
        Throwable cause = exception;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage() == null ? "unreadable body" : cause.getMessage();
        String reason = message.lines().findFirst().orElse(message);
        return reason.length() > 300 ? reason.substring(0, 300) + "..." : reason;
    }

    private ResponseEntity<Object> validationProblem(Exception exception, ProblemDetail problem,
                                                     Map<String, String> errors, HttpHeaders headers,
                                                     HttpStatusCode status, WebRequest request) {
        problem.setDetail("Request validation failed");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail handleNotFound(ResourceNotFoundException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
        problem.setTitle("Resource not found");
        return problem;
    }

    @ExceptionHandler(DomainValidationException.class)
    ProblemDetail handleDomainValidation(DomainValidationException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setTitle("Invalid request");
        return problem;
    }

    @ExceptionHandler(InvalidStateTransitionException.class)
    ProblemDetail handleInvalidState(InvalidStateTransitionException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        problem.setTitle("Operation not allowed in the current state");
        return problem;
    }
}

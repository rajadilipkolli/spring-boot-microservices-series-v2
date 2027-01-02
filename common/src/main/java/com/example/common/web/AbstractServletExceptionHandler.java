/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.common.web;

import com.example.common.logging.LogSanitizer;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * Shared base exception handler for servlet-based microservices returning RFC 9457 {@link
 * ProblemDetail} responses.
 */
public abstract class AbstractServletExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(AbstractServletExceptionHandler.class);

    protected static final URI VALIDATION_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/validation-error");
    protected static final URI NOT_FOUND_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/not-found");
    protected static final URI CONFLICT_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/conflict");
    protected static final URI INVALID_REQUEST_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/invalid-request");
    protected static final URI SERVICE_UNAVAILABLE_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/service-unavailable");
    protected static final URI INTERNAL_ERROR_TYPE =
            URI.create("https://api.microservices.com/errors/internal-error");

    /** Returns HTTP 400 problem details with field violations sorted by field name. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleValidationErrors(
            MethodArgumentNotValidException ex) {
        log.warn("Validation failed: {}", LogSanitizer.sanitizeException(ex));
        List<ApiValidationError> violations =
                ex.getAllErrors().stream()
                        .filter(FieldError.class::isInstance)
                        .map(FieldError.class::cast)
                        .map(fieldError ->
                                new ApiValidationError(
                                        fieldError.getObjectName(),
                                        fieldError.getField(),
                                        fieldError.getRejectedValue(),
                                        Objects.requireNonNullElse(
                                                fieldError.getDefaultMessage(), "Invalid value")))
                        .sorted(
                                Comparator.comparing(
                                        ApiValidationError::field,
                                        Comparator.nullsLast(String::compareTo)))
                        .toList();
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.BAD_REQUEST,
                        "Invalid request content.",
                        "Constraint Violation",
                        VALIDATION_ERROR_TYPE);
        problemDetail.setProperty("violations", violations);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /** Returns HTTP 400 problem details with the sanitized constraint violation message. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex) {
        log.warn("Constraint violation: {}", LogSanitizer.sanitizeException(ex));
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.BAD_REQUEST,
                        LogSanitizer.sanitizeException(ex),
                        "Constraint Violation",
                        VALIDATION_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /** Returns HTTP 500 problem details with a generic message for an unexpected error. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<@NonNull ProblemDetail> handleGenericException(Exception ex) {
        log.error("Unexpected error occurred: ", ex);
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "An unexpected error occurred",
                        "Internal Server Error",
                        INTERNAL_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problemDetail);
    }

    protected ProblemDetail buildProblemDetail(
            HttpStatus status, String detail, String title, URI type) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setTitle(title);
        problemDetail.setType(type);
        problemDetail.setProperty("timestamp", Instant.now());
        return problemDetail;
    }

    /** Structured field-level validation error included in ProblemDetail responses. */
    public record ApiValidationError(
            String object, String field, Object rejectedValue, String message) {}
}

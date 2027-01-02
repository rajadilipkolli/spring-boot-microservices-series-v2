/*
 * Licensed under the MIT License.
 * Copyright (c) 2022-2026 Raja Kolli.
 */

package com.example.inventoryservice.inventory.exception;

import com.example.common.logging.LogSanitizer;
import com.example.common.web.AbstractServletExceptionHandler;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class GlobalExceptionHandler extends AbstractServletExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Returns HTTP 400 problem details with violations sorted by property path, with null paths
     * last.
     */
    @Override
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex) {
        log.warn("Constraint violation: {}", ex.getMessage());
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.BAD_REQUEST,
                        ex.getMessage(),
                        "Constraint Violation",
                        VALIDATION_ERROR_TYPE);
        var violations =
                ex.getConstraintViolations().stream()
                        .map(cv ->
                                new ApiValidationError(
                                        cv.getRootBeanClass().getSimpleName(),
                                        cv.getPropertyPath() != null
                                                ? cv.getPropertyPath().toString()
                                                : null,
                                        cv.getInvalidValue(),
                                        cv.getMessage()))
                        .sorted(
                                Comparator.comparing(
                                        ApiValidationError::field,
                                        Comparator.nullsLast(String::compareTo)))
                        .toList();
        problemDetail.setProperty("violations", violations);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /** Returns HTTP 400 problem details for an unreadable request body. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex) {
        log.warn("Bad request: {}", LogSanitizer.sanitizeException(ex));
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.BAD_REQUEST,
                        "Invalid request format",
                        "Bad Request",
                        URI.create("https://api.microservices.com/errors/bad-request"));
        problemDetail.setProperty("error", "Invalid JSON format");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /** Returns HTTP 400 problem details for a missing request parameter or header. */
    @ExceptionHandler({
        MissingServletRequestParameterException.class,
        MissingRequestHeaderException.class
    })
    public ResponseEntity<@NonNull ProblemDetail> handleMissingRequestValue(
            MissingRequestValueException ex) {
        String sanitized = LogSanitizer.sanitizeException(ex);
        log.warn("Missing request value: {}", sanitized);
        ProblemDetail problemDetail =
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, sanitized);
        problemDetail.setTitle("Bad Request");
        problemDetail.setProperty("timestamp", Instant.now());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /** Returns the status and problem detail carried by the duplicate-product exception. */
    @ExceptionHandler(ProductAlreadyExistsException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleProductAlreadyExistsException(
            ProductAlreadyExistsException ex) {
        log.warn("Product already exists: {}", LogSanitizer.sanitizeException(ex));
        ProblemDetail problemDetail = ex.getBody();
        return ResponseEntity.status(ex.getStatusCode()).body(problemDetail);
    }
}

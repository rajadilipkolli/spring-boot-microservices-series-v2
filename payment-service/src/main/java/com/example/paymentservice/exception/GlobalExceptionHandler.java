/*** Licensed under MIT License Copyright (c) 2022-2026 Raja Kolli. ***/
package com.example.paymentservice.exception;

import com.example.common.logging.LogSanitizer;
import com.example.common.web.AbstractServletExceptionHandler;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpServerErrorException;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler extends AbstractServletExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Returns HTTP 404 problem details with the sanitized customer error message. */
    @ExceptionHandler(CustomerNotFoundException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleCustomerNotFound(
            CustomerNotFoundException ex) {
        log.warn("Customer not found: {}", LogSanitizer.sanitizeException(ex));

        // Use the ProblemDetail from the exception itself since it already has proper formatting
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.NOT_FOUND,
                        LogSanitizer.sanitizeException(ex),
                        "Customer Not Found",
                        NOT_FOUND_ERROR_TYPE);
        problemDetail.setProperty("errorCategory", "Generic");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
    }

    /**
     * Returns HTTP 409 problem details for a duplicate customer.
     *
     * @param ex the duplicate-customer failure
     * @return the conflict response with a timestamp and sanitized error details
     */
    @ExceptionHandler(CustomerExistsException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleCustomerExists(CustomerExistsException ex) {
        log.warn("Customer already exists: {}", LogSanitizer.sanitizeException(ex));

        // Use the ProblemDetail from the exception itself since it already has proper formatting
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.CONFLICT,
                        LogSanitizer.sanitizeException(ex),
                        "Customer Already Exists",
                        CONFLICT_ERROR_TYPE);
        problemDetail.setProperty("errorCategory", "Generic");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problemDetail);
    }

    /** Returns HTTP 400 problem details with the sanitized argument error message. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleIllegalArgument(
            IllegalArgumentException ex) {
        log.warn("Illegal argument: {}", LogSanitizer.sanitizeException(ex));
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.BAD_REQUEST,
                        LogSanitizer.sanitizeException(ex),
                        "Invalid Request",
                        INVALID_REQUEST_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problemDetail);
    }

    /**
     * Converts an upstream HTTP server error to an HTTP 503 problem response with a generic order
     * service unavailable message, and a timestamp.
     */
    @ExceptionHandler(HttpServerErrorException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleOrderServiceError(
            HttpServerErrorException ex) {
        log.warn("Order service error: {}", LogSanitizer.sanitizeException(ex));

        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "The order service is currently unavailable.",
                        "Service Unavailable",
                        SERVICE_UNAVAILABLE_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problemDetail);
    }

    /**
     * Converts a rejected circuit breaker call to an HTTP 503 problem response reporting an open
     * order service circuit, with a timestamp.
     */
    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleCircuitBreakerOpen(
            CallNotPermittedException ex) {
        log.warn(
                "Circuit breaker prevented access to order service: {}",
                LogSanitizer.sanitizeException(ex));

        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "The order service circuit breaker is currently open.",
                        "Service Unavailable",
                        SERVICE_UNAVAILABLE_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problemDetail);
    }
}

/***
<p>
    Licensed under MIT License Copyright (c) 2022-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.exception;

import com.example.common.logging.LogSanitizer;
import com.example.common.web.AbstractServletExceptionHandler;
import jakarta.persistence.EntityNotFoundException;
import java.time.Instant;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler extends AbstractServletExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Returns HTTP 404 problem details with the sanitized order error message. */
    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleOrderNotFound(OrderNotFoundException ex) {
        log.warn("Order not found: {}", LogSanitizer.sanitizeException(ex));

        // Use the ProblemDetail from the exception itself since it already has proper formatting
        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.NOT_FOUND,
                        LogSanitizer.sanitizeException(ex),
                        "Order Not Found",
                        NOT_FOUND_ERROR_TYPE);
        problemDetail.setProperty("errorCategory", "Generic");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
    }

    /** Returns HTTP 404 problem details with the sanitized product error message. */
    @ExceptionHandler(ProductNotFoundException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleProductNotFound(
            ProductNotFoundException ex) {
        log.warn("Product not found: {}", LogSanitizer.sanitizeException(ex));

        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.NOT_FOUND,
                        LogSanitizer.sanitizeException(ex),
                        "Product Not Found",
                        NOT_FOUND_ERROR_TYPE);
        problemDetail.setProperty("errorCategory", "Generic");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
    }

    /** Returns HTTP 404 problem details with the sanitized entity error message. */
    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleEntityNotFound(EntityNotFoundException ex) {
        log.warn("Entity not found: {}", LogSanitizer.sanitizeException(ex));

        ProblemDetail problemDetail =
                buildProblemDetail(
                        HttpStatus.NOT_FOUND,
                        LogSanitizer.sanitizeException(ex),
                        "Resource Not Found",
                        NOT_FOUND_ERROR_TYPE);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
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

    /** Returns HTTP 400 problem details when a required request header is missing. */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<@NonNull ProblemDetail> handleMissingRequestHeader(
            MissingRequestHeaderException ex) {
        log.warn("Missing request header: {}", LogSanitizer.sanitizeException(ex));
        ProblemDetail problemDetail = ex.getBody();
        problemDetail.setProperty("timestamp", Instant.now());
        return ResponseEntity.status(ex.getStatusCode()).body(problemDetail);
    }
}

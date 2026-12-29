/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.web.controllers;

import com.example.common.dto.PagedResult;
import com.example.common.logging.LogSanitizer;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.exception.OrderNotFoundException;
import com.example.orderservice.model.request.OrderPaginationRequest;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.services.OrderGeneratorService;
import com.example.orderservice.services.OrderService;
import com.example.orderservice.web.api.OrderApi;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@Validated
@Loggable
public class OrderController implements OrderApi {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);
    private final OrderService orderService;
    private final OrderGeneratorService orderGeneratorService;

    OrderController(OrderService orderService, OrderGeneratorService orderGeneratorService) {
        this.orderService = orderService;
        this.orderGeneratorService = orderGeneratorService;
    }

    @GetMapping
    @Override
    public PagedResult<OrderResponse> getAllOrders(
            @Valid @ModelAttribute OrderPaginationRequest pagination, Sort sort) {
        return orderService.findAllOrders(pagination.toPageable(sort));
    }

    @GetMapping("/{id}")
    // @Retry(name = "order-api", fallbackMethod = "hardcodedResponse")
    @CircuitBreaker(name = "default", fallbackMethod = "hardcodedResponse")
    @RateLimiter(name = "default")
    @Bulkhead(name = "order-api")
    @Override
    public ResponseEntity<OrderResponse> getOrderById(
            @PathVariable Long id, @RequestParam(required = false) Integer delay) {
        // Allow tests to simulate slow responses by sleeping for `delay` seconds
        if (delay != null && delay > 0) {
            try {
                TimeUnit.SECONDS.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return orderService
                .findOrderByIdAsResponse(id)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new OrderNotFoundException(id));
    }

    ResponseEntity<OrderResponse> hardcodedResponse(Long id, Integer delay, Exception ex) {
        if (ex instanceof OrderNotFoundException orderNotFoundException) {
            throw orderNotFoundException;
        }
        log.error("Exception occurred: {}", LogSanitizer.sanitizeException(ex));
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(OrderResponse.emptyResponse(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody @Valid OrderRequest orderRequest) {
        OrderResponse orderResponse =
                idempotencyKey == null || idempotencyKey.isBlank()
                        ? orderService.saveOrder(orderRequest)
                        : orderService.saveOrder(orderRequest, idempotencyKey.strip());
        return ResponseEntity.created(URI.create("/api/orders/" + orderResponse.orderId()))
                .body(orderResponse);
    }

    @PutMapping("/{id}")
    @Override
    public ResponseEntity<OrderResponse> updateOrder(
            @PathVariable Long id, @RequestBody @Valid OrderRequest orderRequest) {
        return orderService
                .findOrderById(id)
                .map(orderObj ->
                        ResponseEntity.ok(orderService.updateOrder(orderRequest, orderObj)))
                .orElseThrow(() -> new OrderNotFoundException(id));
    }

    /**
     * Soft deletes an active order and returns HTTP 202 with no body. Persistence failures
     * propagate.
     *
     * @throws OrderNotFoundException if the order is absent or already deleted
     */
    @DeleteMapping("/{id}")
    @Override
    public ResponseEntity<Void> deleteOrder(@PathVariable Long id) {
        orderService.deleteOrderById(id);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/generate")
    @Override
    public GenericResponse createMockOrders(
            @RequestHeader(name = "Idempotency-Key", required = true) String idempotencyKey,
            @RequestParam(required = false)
                    @Min(1)
                    @Max(OrderGeneratorService.MAX_GENERATION_BATCH_SIZE)
                    Integer batchSize) {
        orderGeneratorService.generateOrders(
                idempotencyKey, batchSize, TenantContext.getTenantId().orElse(null));
        return new GenericResponse(true);
    }

    @GetMapping("/customer/{id}")
    @Override
    public ResponseEntity<PagedResult<OrderResponse>> ordersByCustomerId(
            @PathVariable Long id, Pageable pageable) {
        return ResponseEntity.ok(orderService.getOrdersByCustomerId(id, pageable));
    }

    /**
     * Validates the similarity threshold and delegates the order search to the service.
     *
     * @param term required search text
     * @param mode search mode, defaulting to "keyword" when omitted
     * @param customerId customer to filter by, or null for all customers
     * @param status status to filter by, or null for all statuses
     * @param threshold additional similarity cutoff, defaulting to 0.3 when omitted; ignored in
     *     keyword mode
     * @param pageable pagination options
     * @return an HTTP 200 response containing matching orders and pagination metadata
     * @throws IllegalArgumentException if a supplied similarity threshold is outside 0.0 to 1.0
     */
    @RequestMapping(value = "/search", method = RequestMethod.QUERY)
    @Override
    public ResponseEntity<PagedResult<OrderResponse>> searchOrders(
            @RequestParam @NotBlank String term,
            @RequestParam(defaultValue = "keyword", required = false) String mode,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Double threshold,
            Pageable pageable) {
        if ("similarity".equalsIgnoreCase(mode)
                && threshold != null
                && (threshold < 0.0 || threshold > 1.0)) {
            throw new IllegalArgumentException("Threshold must be between 0.0 and 1.0");
        }
        return ResponseEntity.ok(
                orderService.searchOrders(term, mode, customerId, status, threshold, pageable));
    }

    @Schema(description = "Generic operation response")
    public record GenericResponse(
            @Schema(
                            description = "Indicates whether the operation was successful",
                            example = "true")
                    boolean success) {}
}

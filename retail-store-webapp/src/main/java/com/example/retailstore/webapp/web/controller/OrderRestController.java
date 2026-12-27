package com.example.retailstore.webapp.web.controller;

import com.example.common.dto.PagedResult;
import com.example.common.logging.LogSanitizer;
import com.example.retailstore.webapp.clients.order.CreateOrderRequest;
import com.example.retailstore.webapp.clients.order.OrderConfirmationDTO;
import com.example.retailstore.webapp.clients.order.OrderResponse;
import com.example.retailstore.webapp.services.OrderService;
import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class OrderRestController {

    private static final Logger log = LoggerFactory.getLogger(OrderRestController.class);
    private static final Set<String> TERMINAL_STATUSES = Set.of("CONFIRMED", "REJECTED", "ROLLBACK", "CANCELLED");

    private final OrderService orderService;
    private final ExecutorService sseExecutor = Executors.newVirtualThreadPerTaskExecutor();

    OrderRestController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PreDestroy
    void shutdownExecutor() {
        sseExecutor.close();
    }

    /**
     * Retrieves an order only if it belongs to the customer identified by the current user's
     * email, and adds that customer's details to the returned order.
     *
     * @param orderNumber value forwarded as the downstream order ID
     * @return the customer's order with customer details populated
     */
    @GetMapping("/api/orders/{orderNumber}")
    OrderResponse getOrder(@PathVariable String orderNumber) {
        log.info("Fetching order details for orderNumber: {}", LogSanitizer.sanitizeForLog(orderNumber));
        return orderService.getOrder(orderNumber);
    }

    /**
     * Streams live order saga status updates over Server-Sent Events until the order reaches a
     * terminal status or the maximum poll window expires.
     */
    @GetMapping(value = "/api/orders/{orderNumber}/status-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter streamOrderStatus(@PathVariable String orderNumber) {
        SseEmitter emitter = new SseEmitter(60_000L);
        SecurityContext securityContext = SecurityContextHolder.getContext();
        AtomicBoolean active = new AtomicBoolean(true);
        emitter.onCompletion(() -> active.set(false));
        emitter.onTimeout(() -> active.set(false));
        emitter.onError(ex -> active.set(false));

        sseExecutor.submit(() -> {
            SecurityContextHolder.setContext(securityContext);
            try {
                for (int attempt = 0; attempt < 20 && active.get(); attempt++) {
                    OrderResponse order = orderService.getOrder(orderNumber);
                    emitter.send(SseEmitter.event().name("order-status").data(order));
                    String status =
                            order.getStatus() == null ? "" : order.getStatus().toUpperCase();
                    if (TERMINAL_STATUSES.contains(status)) {
                        break;
                    }
                    Thread.sleep(1_500L);
                }
                emitter.complete();
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                emitter.complete();
            } catch (Exception ex) {
                log.debug(
                        "Order status stream ended for {}: {}",
                        LogSanitizer.sanitizeForLog(orderNumber),
                        LogSanitizer.sanitizeException(ex));
                emitter.completeWithError(ex);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        return emitter;
    }

    /**
     * Retrieves orders for the customer identified by the current user's email using downstream
     * default pagination. Customer lookup and order retrieval failures propagate to the caller.
     *
     * @return the customer's order page returned by the order service
     */
    @GetMapping("/api/orders")
    PagedResult<OrderResponse> getOrders() {
        log.info("Fetching orders");
        return orderService.getOrders();
    }

    /**
     * Creates an order using the customer ID resolved from the current user's email.
     *
     * @param orderRequest items and delivery address to submit; customer details are not forwarded
     * @param idempotencyKey optional idempotency key forwarded to order-service
     * @return the downstream order confirmation
     */
    @PostMapping("/api/orders")
    OrderConfirmationDTO createOrder(
            @Valid @RequestBody CreateOrderRequest orderRequest,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        log.info("Creating order: {}", LogSanitizer.sanitizeForLog(String.valueOf(orderRequest)));
        return orderService.createOrder(orderRequest, idempotencyKey);
    }
}

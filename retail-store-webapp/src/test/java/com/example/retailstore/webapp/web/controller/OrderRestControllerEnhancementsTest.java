package com.example.retailstore.webapp.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.retailstore.webapp.clients.order.Address;
import com.example.retailstore.webapp.clients.order.CreateOrderRequest;
import com.example.retailstore.webapp.clients.order.OrderConfirmationDTO;
import com.example.retailstore.webapp.clients.order.OrderResponse;
import com.example.retailstore.webapp.services.OrderService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class OrderRestControllerEnhancementsTest {

    @Test
    void createOrder_forwardsIdempotencyKey() {
        OrderService orderService = mock(OrderService.class);
        OrderRestController controller = new OrderRestController(orderService);
        try {
            CreateOrderRequest request = new CreateOrderRequest(
                    List.of(), null, new Address("1 Main St", null, "City", "ST", "12345", "USA"));
            OrderConfirmationDTO confirmation = new OrderConfirmationDTO(42L, 1L, "NEW");
            when(orderService.createOrder(any(CreateOrderRequest.class), eq("idem-123")))
                    .thenReturn(confirmation);

            OrderConfirmationDTO result = controller.createOrder(request, "idem-123");

            assertThat(result.orderId()).isEqualTo(42L);
            verify(orderService).createOrder(request, "idem-123");
        } finally {
            controller.shutdownExecutor();
        }
    }

    @Test
    void streamOrderStatus_returnsSseEmitterAndQueriesOrder() throws Exception {
        OrderService orderService = mock(OrderService.class);
        OrderRestController controller = new OrderRestController(orderService);
        try {
            OrderResponse confirmed = new OrderResponse();
            confirmed.setOrderId(99L);
            confirmed.setStatus("CONFIRMED");
            when(orderService.getOrder("99")).thenReturn(confirmed);

            SseEmitter emitter = controller.streamOrderStatus("99");

            assertThat(emitter).isNotNull();
            Thread.sleep(200);
            verify(orderService).getOrder("99");
        } finally {
            controller.shutdownExecutor();
        }
    }
}

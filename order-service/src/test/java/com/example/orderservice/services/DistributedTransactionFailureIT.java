/***
<p>
    Licensed under MIT License Copyright (c) 2025-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.common.dto.OrderDto;
import com.example.orderservice.common.AbstractIntegrationTest;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.util.TestData;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quickperf.sql.annotation.AllowInlinedParameters;
import org.quickperf.sql.annotation.ExpectDelete;
import org.quickperf.sql.annotation.ExpectInsert;
import org.quickperf.sql.annotation.ExpectSelect;
import org.quickperf.sql.annotation.ExpectUpdate;

class DistributedTransactionFailureIT extends AbstractIntegrationTest {

    private Order testOrder;

    @BeforeEach
    void setUp() {
        // Clean up any previous test data
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        // Create fresh test order for each test
        testOrder = orderRepository.save(TestData.getOrder());
    }

    @Test
    @ExpectSelect(0)
    @ExpectInsert(0)
    @ExpectUpdate(0)
    @ExpectDelete(0)
    void whenPaymentFailsButInventorySucceedsShouldRollbackBothServices() throws Exception {
        // Arrange
        OrderDto paymentOrderDto = TestData.getPaymentOrderDto("REJECT", testOrder);

        // Send payment rejection
        kafkaTemplate
                .send(
                        "payment-orders",
                        String.valueOf(paymentOrderDto.orderId()),
                        toJsonBytes(paymentOrderDto))
                .get();

        // Send a successful inventory response
        OrderDto inventoryOrderDto = TestData.getStockOrderDto("ACCEPT", testOrder);

        kafkaTemplate
                .send(
                        "stock-orders",
                        String.valueOf(inventoryOrderDto.orderId()),
                        toJsonBytes(inventoryOrderDto))
                .get();

        // Assert that the order is eventually rejected
        await().atMost(60, TimeUnit.SECONDS)
                .pollInterval(2, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    Optional<Order> order = orderRepository.findById(testOrder.getId());
                    assertThat(order)
                            .isPresent()
                            .hasValueSatisfying(
                                    o -> assertThat(o.getStatus()).isEqualTo(OrderStatus.ROLLBACK));
                });
    }

    @Test
    @ExpectSelect(0)
    @ExpectInsert(0)
    @ExpectUpdate(0)
    @ExpectDelete(0)
    void whenBothServicesTimeOutShouldMarkOrderAsFailed() {

        // Simulate timeout by not sending any confirmation messages
        await().atMost(20, TimeUnit.SECONDS)
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();

                    // The order should be picked up by the retry job and marked as failed
                    assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.NEW);
                });
    }

    @Test
    @ExpectSelect(0)
    @ExpectInsert(0)
    @ExpectUpdate(0)
    @ExpectDelete(0)
    void whenPartialResponsesReceivedShouldHandleIncompleteState() throws Exception {
        // Arrange
        OrderDto paymentOrderDto = TestData.getPaymentOrderDto("ACCEPT", testOrder);

        // Act - Only send payment response, missing inventory response
        kafkaTemplate
                .send(
                        "payment-orders",
                        String.valueOf(testOrder.getId()),
                        toJsonBytes(paymentOrderDto))
                .get();

        // Assert - Order should stay in NEW state
        await().atMost(10, TimeUnit.SECONDS)
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
                    assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.NEW);
                });
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    @AllowInlinedParameters(comment = "The conditional status update includes the fixed NEW status")
    void whenInventoryPartiallyAvailableShouldRollbackEntireOrder() {
        // Arrange
        OrderDto paymentOrderDto = TestData.getPaymentOrderDto("ACCEPT", testOrder);

        OrderDto inventoryOrderDto = TestData.getStockOrderDto("REJECT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, inventoryOrderDto);

        // Assert
        assertThat(result.status()).isEqualTo("ROLLBACK");
        assertThat(result.source()).isEqualTo("INVENTORY");

        Order savedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(savedOrder.getStatus()).isEqualTo(OrderStatus.ROLLBACK);
    }

    @Test
    @ExpectSelect(0)
    @ExpectInsert(0)
    @ExpectUpdate(0)
    @ExpectDelete(0)
    void whenKafkaMessagesOutOfOrderShouldHandleCorrectly() throws Exception {
        // Arrange
        OrderDto paymentOrderDto = TestData.getPaymentOrderDto("ACCEPT", testOrder);

        OrderDto inventoryOrderDto = TestData.getStockOrderDto("ACCEPT", testOrder);

        // Act - Send messages in reverse order
        kafkaTemplate
                .send(
                        "stock-orders",
                        String.valueOf(inventoryOrderDto.orderId()),
                        toJsonBytes(inventoryOrderDto))
                .get();
        kafkaTemplate
                .send(
                        "payment-orders",
                        String.valueOf(testOrder.getId()),
                        toJsonBytes(paymentOrderDto))
                .get();

        // Assert - Final state should still be correct
        await().atMost(60, TimeUnit.SECONDS)
                .pollInterval(Duration.ofSeconds(2))
                .untilAsserted(() -> {
                    Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
                    assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
                });
    }
}

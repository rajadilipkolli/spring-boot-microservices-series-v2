/***
<p>
    Licensed under MIT License Copyright (c) 2025-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import static com.example.orderservice.util.TestData.getPaymentOrderDto;
import static com.example.orderservice.util.TestData.getStockOrderDto;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.common.dto.OrderDto;
import com.example.orderservice.common.AbstractIntegrationTest;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.util.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quickperf.sql.annotation.AllowDuplicateSelects;
import org.quickperf.sql.annotation.AllowInlinedParameters;
import org.quickperf.sql.annotation.ExpectDelete;
import org.quickperf.sql.annotation.ExpectInsert;
import org.quickperf.sql.annotation.ExpectSelect;
import org.quickperf.sql.annotation.ExpectUpdate;

@AllowInlinedParameters(comment = "The conditional status update includes the fixed NEW status")
class OrderManageServiceIT extends AbstractIntegrationTest {

    private Order testOrder;

    @BeforeEach
    void setUp() {
        // Clean up any previous test data
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        // Create fresh test order for each test
        testOrder = TestData.getOrder();
        testOrder = orderRepository.save(testOrder);
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    void confirm_BothPaymentAndStockAreAccepted_ShouldUpdateOrderStatusToConfirmed() {
        // Arrange
        OrderDto paymentOrderDto = getPaymentOrderDto("ACCEPT", testOrder);

        OrderDto stockOrderDto = getStockOrderDto("ACCEPT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, stockOrderDto);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("CONFIRMED");
        assertThat(result.source()).isNull();
        assertThat(result.orderId()).isEqualTo(testOrder.getId());
        assertThat(result.customerId()).isEqualTo(testOrder.getCustomerId());

        // Verify database was updated
        Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(updatedOrder.getSource()).isNull();

        // Verify the result matches what we would expect from the service logic
        assertThat(result)
                .usingRecursiveComparison()
                .isEqualTo(stockOrderDto.withStatusAndSource("CONFIRMED", null));
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    void confirm_BothPaymentAndStockAreRejected_ShouldUpdateOrderStatusToRejected() {
        // Arrange
        OrderDto paymentOrderDto = getPaymentOrderDto("REJECT", testOrder);

        OrderDto stockOrderDto = getStockOrderDto("REJECT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, stockOrderDto);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("REJECTED");
        assertThat(result.source()).isEqualTo("INVENTORY");
        assertThat(result.orderId()).isEqualTo(testOrder.getId());
        assertThat(result.customerId()).isEqualTo(testOrder.getCustomerId());

        // Verify database was updated
        Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(updatedOrder.getSource()).isEqualTo("INVENTORY");

        // Verify the result matches what we would expect based on the input
        assertThat(result)
                .usingRecursiveComparison()
                .isEqualTo(stockOrderDto.withStatusAndSource("REJECTED", "INVENTORY"));
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    void
            confirm_PaymentIsRejectedAndStockIsAccepted_ShouldUpdateOrderStatusToRollbackWithPaymentSource() {
        // Arrange
        OrderDto paymentOrderDto = getPaymentOrderDto("REJECT", testOrder);

        OrderDto stockOrderDto = getStockOrderDto("ACCEPT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, stockOrderDto);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("ROLLBACK");
        assertThat(result.source()).isEqualTo("PAYMENT");
        assertThat(result.orderId()).isEqualTo(testOrder.getId());
        assertThat(result.customerId()).isEqualTo(testOrder.getCustomerId());

        // Verify database was updated
        Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.ROLLBACK);
        assertThat(updatedOrder.getSource()).isEqualTo("PAYMENT");

        // Verify the source is from payment service specifically
        assertThat(updatedOrder.getSource()).isNotEqualTo(stockOrderDto.source());
        assertThat(updatedOrder.getSource()).isEqualTo(paymentOrderDto.source());

        // Verify the result matches what we would expect based on the input
        assertThat(result)
                .usingRecursiveComparison()
                .isEqualTo(stockOrderDto.withStatusAndSource("ROLLBACK", "PAYMENT"));
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    void
            confirm_PaymentIsAcceptedAndStockIsRejected_ShouldUpdateOrderStatusToRollbackWithInventorySource() {
        // Arrange
        OrderDto paymentOrderDto = getPaymentOrderDto("ACCEPT", testOrder);

        OrderDto stockOrderDto = getStockOrderDto("REJECT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, stockOrderDto);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("ROLLBACK");
        assertThat(result.source()).isEqualTo("INVENTORY");
        assertThat(result.orderId()).isEqualTo(testOrder.getId());
        assertThat(result.customerId()).isEqualTo(testOrder.getCustomerId());

        // Verify items array is preserved
        assertThat(result.items()).isEqualTo(stockOrderDto.items());

        // Verify database was updated
        Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.ROLLBACK);
        assertThat(updatedOrder.getSource()).isEqualTo("INVENTORY");

        // Verify the source is from inventory service specifically
        assertThat(updatedOrder.getSource()).isEqualTo(stockOrderDto.source());
        assertThat(updatedOrder.getSource()).isNotEqualTo(paymentOrderDto.source());

        // Verify the result matches what we would expect based on the input
        assertThat(result)
                .usingRecursiveComparison()
                .isEqualTo(stockOrderDto.withStatusAndSource("ROLLBACK", "INVENTORY"));
    }

    @Test
    @ExpectSelect(1)
    @ExpectInsert(0)
    @ExpectUpdate(1)
    @ExpectDelete(0)
    void verify_OrderDtoStructureIsPreservedAfterConfirmation() {
        // Arrange
        OrderDto paymentOrderDto = getPaymentOrderDto("ACCEPT", testOrder);
        OrderDto stockOrderDto = getStockOrderDto("ACCEPT", testOrder);

        // Act
        OrderDto result = orderManageService.confirm(paymentOrderDto, stockOrderDto);

        // Assert
        // Verify that the result has all original order properties except for the changed status
        // and source
        assertThat(result.orderId()).isEqualTo(stockOrderDto.orderId());
        assertThat(result.customerId()).isEqualTo(stockOrderDto.customerId());
        assertThat(result.items()).isEqualTo(stockOrderDto.items());

        // Verify that only status and source are changed
        assertThat(result.status()).isEqualTo("CONFIRMED");
        assertThat(result.source()).isNull();

        // Verify database state after update
        Order updatedOrder = orderRepository.findById(testOrder.getId()).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(updatedOrder.getSource()).isNull();
        assertThat(updatedOrder.getCustomerId()).isEqualTo(testOrder.getCustomerId());
    }

    @Test
    @ExpectSelect(2)
    @ExpectInsert(0)
    @ExpectUpdate(2)
    @ExpectDelete(0)
    @AllowDuplicateSelects(
            comment = "The rejected transition and test both read the retained status")
    void lateRejectionDoesNotReplaceConfirmation() {
        var payment = getPaymentOrderDto("ACCEPT", testOrder);
        var stock = getStockOrderDto("ACCEPT", testOrder);
        orderManageService.confirm(payment, stock);
        var result =
                orderManageService.confirm(
                        payment.withAttemptId("retry"),
                        stock.withStatusAndSource("REJECT", "INVENTORY").withAttemptId("retry"));
        assertThat(result).isNull();
        assertThat(orderRepository.findById(testOrder.getId()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.CONFIRMED);
    }
}

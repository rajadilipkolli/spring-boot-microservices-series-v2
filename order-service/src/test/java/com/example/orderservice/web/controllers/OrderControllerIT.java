/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.web.controllers;

import static com.example.orderservice.util.TestData.getOrderDto;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.common.dto.OrderDto;
import com.example.orderservice.common.AbstractIntegrationTest;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderItem;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.model.Address;
import com.example.orderservice.model.request.OrderItemRequest;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.util.TestData;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quickperf.sql.annotation.AllowDuplicateSelects;
import org.quickperf.sql.annotation.ExpectInsert;
import org.quickperf.sql.annotation.ExpectJdbcBatching;
import org.quickperf.sql.annotation.ExpectSelect;
import org.quickperf.sql.annotation.ExpectUpdate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.NestedTestConfiguration;
import org.springframework.test.web.servlet.MvcResult;

@NestedTestConfiguration(NestedTestConfiguration.EnclosingConfiguration.OVERRIDE)
class OrderControllerIT extends AbstractIntegrationTest {

    private List<Order> orderList = null;

    @BeforeEach
    void setUp() {
        testKafkaListenerConfig.reset();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();

        orderList = new ArrayList<>();
        Order order1 = TestData.getOrder();
        this.orderList.add(order1);
        Order order2 =
                new Order()
                        .setCustomerId(1L)
                        .setStatus(OrderStatus.NEW)
                        .setDeliveryAddress(
                                new Address(
                                        "Junit Address11",
                                        "AddressLine12",
                                        "city2",
                                        "state2",
                                        "zipCode2",
                                        "country2"));
        this.orderList.add(order2);
        OrderItem orderItem =
                new OrderItem()
                        .setProductCode("Product3")
                        .setQuantity(100)
                        .setProductPrice(BigDecimal.ONE);
        Order order3 =
                new Order()
                        .setCustomerId(1L)
                        .setStatus(OrderStatus.NEW)
                        .setDeliveryAddress(
                                new Address(
                                        "Junit Address31",
                                        "AddressLine32",
                                        "city3",
                                        "state3",
                                        "zipCode3",
                                        "country3"));
        order3.addOrderItem(orderItem);
        this.orderList.add(order3);

        orderList = orderRepository.saveAll(orderList);
    }

    @Nested
    @DisplayName("find methods")
    class Find extends AbstractIntegrationTest {

        @Test
        @ExpectSelect(2)
        void shouldFetchAllOrders() throws Exception {
            mockMvc.perform(get("/api/orders"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.size()", is(8)))
                    .andExpect(jsonPath("$.data.size()", is(orderList.size())))
                    .andExpect(jsonPath("$.totalElements", is(3)))
                    .andExpect(jsonPath("$.pageNumber", is(1)))
                    .andExpect(jsonPath("$.totalPages", is(1)))
                    .andExpect(jsonPath("$.isFirst", is(true)))
                    .andExpect(jsonPath("$.isLast", is(true)))
                    .andExpect(jsonPath("$.hasNext", is(false)))
                    .andExpect(jsonPath("$.hasPrevious", is(false)))
                    .andExpect(
                            jsonPath(
                                    "$.data[0].items.size()",
                                    is(orderList.getFirst().getItems().size())));
        }

        /**
         * Verifies that order lookup returns order details with order and customer IDs encoded as
         * strings.
         */
        @Test
        @ExpectSelect(1)
        void shouldFindOrderById() throws Exception {
            Order order = orderList.getFirst();
            Long orderId = order.getId();

            mockMvc.perform(get("/api/orders/{id}", orderId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderId", is(orderId.toString())))
                    .andExpect(jsonPath("$.customerId", is(order.getCustomerId().toString())))
                    .andExpect(jsonPath("$.status", is(order.getStatus().name())))
                    .andExpect(jsonPath("$.source", is(order.getSource())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.addressLine1",
                                    is(order.getDeliveryAddress().addressLine1())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.addressLine2",
                                    is(order.getDeliveryAddress().addressLine2())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.city",
                                    is(order.getDeliveryAddress().city())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.state",
                                    is(order.getDeliveryAddress().state())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.zipCode",
                                    is(order.getDeliveryAddress().zipCode())))
                    .andExpect(
                            jsonPath(
                                    "$.deliveryAddress.country",
                                    is(order.getDeliveryAddress().country())))
                    .andExpect(jsonPath("$.totalPrice").value(closeTo(201.00, 0.01)))
                    .andExpect(jsonPath("$.items.size()", is(order.getItems().size())));
        }

        @Test
        @ExpectSelect(1)
        void shouldReturn404WhenFetchingNonExistingOrder() throws Exception {
            Long orderId = 10_000L;
            mockMvc.perform(get("/api/orders/{id}", orderId))
                    .andExpect(status().isNotFound())
                    .andExpect(
                            header().string(
                                            "Content-Type",
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type", is("https://api.microservices.com/errors/not-found")))
                    .andExpect(jsonPath("$.title", is("Order Not Found")))
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(
                            jsonPath("$.detail")
                                    .value("Order with Id %d not found".formatted(orderId)));
        }
    }

    @Nested
    @DisplayName("save methods")
    class SaveOrder extends AbstractIntegrationTest {

        @Test
        @ExpectSelect(4) // Two counts, soft delete lookup, synchronous replay
        @AllowDuplicateSelects(
                comment = "Compares order counts before and after concurrent creation")
        void concurrentCreationsWithSameKeyReturnOriginalResponse() throws Exception {
            String key = UUID.randomUUID().toString();
            OrderRequest request =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product10", 10, BigDecimal.TEN)),
                            new Address("Line 1", "Line 2", "city", "state", "zipCode", "country"));
            String body = jsonMapper.writeValueAsString(request);
            mockProductsExistsRequest(true, "PRODUCT10");
            long before = orderRepository.count();

            Callable<MvcResult> create =
                    () ->
                            mockMvc.perform(
                                            post("/api/orders")
                                                    .header("Idempotency-Key", key)
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content(body))
                                    .andExpect(status().isCreated())
                                    .andReturn();

            MvcResult original;
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var first = executor.submit(create);
                var second = executor.submit(create);
                original = first.get(30, SECONDS);
                assertThat(second.get(30, SECONDS).getResponse().getContentAsString())
                        .isEqualTo(original.getResponse().getContentAsString());
            }
            assertThat(orderRepository.count()).isEqualTo(before + 1);

            String location = original.getResponse().getHeader(HttpHeaders.LOCATION);
            assertThat(location).isNotBlank();
            mockMvc.perform(delete(location)).andExpect(status().isAccepted());
            mockMvc.perform(
                            post("/api/orders")
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(header().string(HttpHeaders.LOCATION, location))
                    .andExpect(content().json(original.getResponse().getContentAsString()));
        }

        /**
         * Verifies that order creation returns the initial order details with a string customer ID.
         */
        @Test
        @ExpectSelect(1) // Persisted order lookup; the confirmation poll runs on a worker
        @ExpectInsert(3) // Order, item, and outbox job
        @ExpectUpdate(0)
        @ExpectJdbcBatching
        void shouldCreateNewOrder() throws Exception {
            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product10", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));
            mockProductsExistsRequest(true, "PRODUCT10");

            MvcResult mvcResult =
                    mockMvc.perform(
                                    post("/api/orders")
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(jsonMapper.writeValueAsString(orderRequest)))
                            .andExpect(status().isCreated())
                            .andExpect(header().exists("Location"))
                            .andExpect(jsonPath("$.orderId", notNullValue()))
                            .andExpect(
                                    jsonPath(
                                            "$.customerId",
                                            is(orderRequest.customerId().toString())))
                            .andExpect(jsonPath("$.status", is("NEW")))
                            .andExpect(jsonPath("$.source", nullValue()))
                            .andExpect(jsonPath("$.totalPrice").value(closeTo(100.00, 0.01)))
                            .andExpect(jsonPath("$.items.size()", is(1)))
                            .andExpect(jsonPath("$.items[0].itemId", notNullValue()))
                            .andExpect(jsonPath("$.items[0].productId", is("Product10")))
                            .andExpect(jsonPath("$.items[0].quantity", is(10)))
                            .andExpect(jsonPath("$.items[0].productPrice").value(is(10)))
                            .andExpect(jsonPath("$.items[0].price").value(closeTo(100.00, 0.01)))
                            .andExpect(jsonPath("$.createdDate", notNullValue()))
                            .andExpect(jsonPath("$.createdDate", endsWith("Z")))
                            // Verify address fields
                            .andExpect(
                                    jsonPath(
                                            "$.deliveryAddress.addressLine1", is("Junit Address1")))
                            .andExpect(
                                    jsonPath("$.deliveryAddress.addressLine2", is("AddressLine2")))
                            .andExpect(jsonPath("$.deliveryAddress.city", is("city")))
                            .andExpect(jsonPath("$.deliveryAddress.state", is("state")))
                            .andExpect(jsonPath("$.deliveryAddress.zipCode", is("zipCode")))
                            .andExpect(jsonPath("$.deliveryAddress.country", is("country")))
                            .andReturn();

            Long orderId =
                    jsonMapper
                            .readValue(
                                    mvcResult.getResponse().getContentAsString(),
                                    OrderResponse.class)
                            .orderId();

            // Verify the order was actually saved in the database
            Order lastOrder = orderRepository.findOrderById(orderId).orElseThrow();
            assertThat(lastOrder.getCustomerId()).isEqualTo(orderRequest.customerId());
            assertThat(lastOrder.getStatus().name()).isEqualTo("NEW");
            assertThat(lastOrder.getItems()).hasSize(1);
            assertThat(lastOrder.getItems().getFirst().getProductCode()).isEqualTo("Product10");
            assertThat(lastOrder.getItems().getFirst().getQuantity()).isEqualTo(10);

            // Verify Kafka message
            await().atMost(Duration.ofSeconds(15))
                    .pollInterval(Duration.ofMillis(500))
                    .untilAsserted(() -> {
                        Optional<OrderDto> orderDtoOpt =
                                testKafkaListenerConfig.getMessageByOrderId(orderId);
                        assertThat(orderDtoOpt).isPresent();
                        OrderDto orderDto = orderDtoOpt.get();
                        assertThat(orderDto.customerId()).isEqualTo(1L);
                        assertThat(orderDto.status()).isEqualTo("NEW");
                    });

            // Waiting for a short duration to ensure the order is committed before sending events
            SECONDS.sleep(1);
            // Sending events to both payment-orders, stock-orders for streaming to process
            // and confirm the order is created successfully
            OrderDto paymentOrderDto = getOrderDto("PAYMENT", orderId);

            kafkaTemplate
                    .send(
                            "payment-orders",
                            String.valueOf(paymentOrderDto.orderId()),
                            toJsonBytes(paymentOrderDto))
                    .get();
            OrderDto stockOrderDto = getOrderDto("STOCK", orderId);

            kafkaTemplate
                    .send(
                            "stock-orders",
                            String.valueOf(stockOrderDto.orderId()),
                            toJsonBytes(stockOrderDto))
                    .get();

            await().atMost(15, SECONDS)
                    .pollDelay(1, SECONDS)
                    .pollInterval(Duration.ofSeconds(1))
                    .untilAsserted(() ->
                            mockMvc.perform(get("/api/orders/{id}", orderId))
                                    .andExpect(status().isOk())
                                    .andExpect(jsonPath("$.orderId", is(orderId.toString())))
                                    .andExpect(jsonPath("$.status", is("CONFIRMED")))
                                    .andExpect(jsonPath("$.customerId", is("1")))
                                    .andExpect(
                                            jsonPath(
                                                    "$.items.size()",
                                                    is(orderRequest.items().size()))));
        }

        @Test
        @ExpectSelect(0)
        @ExpectInsert(0)
        void shouldCreateNewOrderFails() throws Exception {
            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product2", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));
            mockProductsExistsRequest(false, "PRODUCT2");

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isNotFound())
                    .andExpect(
                            header().string(
                                            HttpHeaders.CONTENT_TYPE,
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type", is("https://api.microservices.com/errors/not-found")))
                    .andExpect(jsonPath("$.title", is("Product Not Found")))
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(
                            jsonPath(
                                    "$.detail",
                                    is("One or More products Not found from [PRODUCT2]")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.errorCategory").value("Generic"));
        }

        @Test
        void whenOrderWithInvalidAddress_shouldThrowValidationException() throws Exception {
            // Arrange
            OrderItemRequest validItem = new OrderItemRequest("ProductCode1", 1, BigDecimal.TEN);
            OrderRequest orderRequest =
                    new OrderRequest(1L, List.of(validItem), new Address("", "", "", "", "", ""));

            // Act & Assert
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(
                            header().string(
                                            HttpHeaders.CONTENT_TYPE,
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations", hasSize(5)))
                    .andExpect(
                            jsonPath("$.violations[0].field", is("deliveryAddress.addressLine1")))
                    .andExpect(jsonPath("$.violations[0].message", is("AddressLine1 is required")))
                    .andExpect(jsonPath("$.violations[1].field", is("deliveryAddress.city")))
                    .andExpect(jsonPath("$.violations[1].message", is("City is required")))
                    .andExpect(jsonPath("$.violations[2].field", is("deliveryAddress.country")))
                    .andExpect(jsonPath("$.violations[2].message", is("Country is required")))
                    .andExpect(jsonPath("$.violations[3].field", is("deliveryAddress.state")))
                    .andExpect(jsonPath("$.violations[3].message", is("State is required")))
                    .andExpect(jsonPath("$.violations[4].field", is("deliveryAddress.zipCode")))
                    .andExpect(jsonPath("$.violations[4].message", is("ZipCode is required")));
        }

        @Test
        void whenOrderWithEmptyItems_shouldThrowValidationException() throws Exception {
            // Arrange
            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            Collections.emptyList(),
                            new Address(
                                    "123 Street", "Apt 1", "City", "State", "12345", "Country"));

            // Act & Assert
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(
                            header().string(
                                            HttpHeaders.CONTENT_TYPE,
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations", hasSize(1)))
                    .andExpect(jsonPath("$.violations[0].field", is("items")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message",
                                    is("Order without items not valid")));
        }

        @Test
        void shouldReturn400WhenCreateNewOrderWithoutItems() throws Exception {
            OrderRequest orderRequest =
                    new OrderRequest(
                            -1L,
                            new ArrayList<>(),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", is("application/problem+json")))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations", hasSize(2)))
                    .andExpect(jsonPath("$.violations[0].field", is("customerId")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message", is("CustomerId should be positive")))
                    .andExpect(jsonPath("$.violations[1].field", is("items")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[1].message", is("Order without items not valid")))
                    .andReturn();
        }

        /**
         * Verifies blank product codes, zero quantities, and zero prices produce field validation
         * errors.
         */
        @Test
        void shouldReturn400WhenOrderItemValidationFails() throws Exception {
            // Test invalid productCode (blank)
            OrderRequest invalidProductCodeRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("", 2, BigDecimal.TEN)),
                            new Address("Line1", "Line2", "City", "State", "12345", "Country"));

            mockProductsExistsRequest(true, "");
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            jsonMapper.writeValueAsString(
                                                    invalidProductCodeRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", is("application/problem+json")))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations[0].field", is("items[0].productCode")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message",
                                    is("Product code must be provided")));

            // Test invalid quantity (zero)
            OrderRequest invalidQuantityRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 0, BigDecimal.TEN)),
                            new Address("Line1", "Line2", "City", "State", "12345", "Country"));

            mockProductsExistsRequest(true, "PRODUCT1");
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(invalidQuantityRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", is("application/problem+json")))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations[0].field", is("items[0].quantity")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message",
                                    is("Quantity should be greater than zero")));

            // Test invalid price (zero)
            OrderRequest invalidPriceRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 2, BigDecimal.ZERO)),
                            new Address("Line1", "Line2", "City", "State", "12345", "Country"));

            mockProductsExistsRequest(true, "PRODUCT1");
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(invalidPriceRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", is("application/problem+json")))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations[0].field", is("items[0].productPrice")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message",
                                    is("Price should be greater than zero")));
        }

        /** Verifies null prices and prices with more than two fractional digits are rejected. */
        @Test
        void shouldReturn400WhenOrderItemPriceIsInvalid() throws Exception {
            OrderRequest invalidScaleRequest =
                    new OrderRequest(
                            1L,
                            List.of(
                                    new OrderItemRequest(
                                            "Product1", 2, BigDecimal.valueOf(10.123))),
                            new Address("Line1", "Line2", "City", "State", "12345", "Country"));

            mockProductsExistsRequest(true, "PRODUCT1");
            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(invalidScaleRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.violations[0].field", is("items[0].productPrice")));

            OrderRequest nullPriceRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 2, null)),
                            new Address("Line1", "Line2", "City", "State", "12345", "Country"));

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(nullPriceRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.violations[0].field", is("items[0].productPrice")));
        }
    }

    @Test
    @ExpectSelect(2) // Request lookup and Hibernate merge
    @ExpectInsert(1) // inserts new order_items row
    @ExpectUpdate(1)
    @ExpectJdbcBatching
    void shouldUpdateOrder() throws Exception {
        mockProductsExistsRequest(true, "PRODUCT1", "PRODUCT4");
        Order order = orderList.getFirst();

        OrderRequest orderRequest = TestData.getOrderRequest(order);

        this.mockMvc
                .perform(
                        put("/api/orders/{id}", order.getId())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(jsonMapper.writeValueAsString(orderRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("NEW")))
                .andExpect(jsonPath("$.totalPrice").value(closeTo(1211.00, 0.01)))
                .andExpect(jsonPath("$.items.size()", is(2)))
                .andExpect(jsonPath("$.items[0].quantity", is(110)))
                .andExpect(jsonPath("$.items[0].price", is(1111.00)))
                .andExpect(jsonPath("$.items[1].quantity", is(100)))
                .andExpect(jsonPath("$.items[1].price", is(100.00)))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.addressLine1",
                                is(orderRequest.deliveryAddress().addressLine1())))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.addressLine2",
                                is(orderRequest.deliveryAddress().addressLine2())))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.city",
                                is(orderRequest.deliveryAddress().city())))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.state",
                                is(orderRequest.deliveryAddress().state())))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.zipCode",
                                is(orderRequest.deliveryAddress().zipCode())))
                .andExpect(
                        jsonPath(
                                "$.deliveryAddress.country",
                                is(orderRequest.deliveryAddress().country())));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    @AllowDuplicateSelects(comment = "Repeats DELETE to verify the soft-deleted order returns 404")
    @ExpectSelect(6)
    void shouldDeleteOrder(int orderIndex) throws Exception {
        Order order = orderList.get(orderIndex);

        this.mockMvc
                .perform(delete("/api/orders/{id}", order.getId()))
                .andExpect(status().isAccepted());

        // Repeated delete must return 404
        this.mockMvc
                .perform(delete("/api/orders/{id}", order.getId()))
                .andExpect(status().isNotFound());

        // Get by ID must return 404
        this.mockMvc
                .perform(get("/api/orders/{id}", order.getId()))
                .andExpect(status().isNotFound());

        // List must exclude soft-deleted order
        this.mockMvc
                .perform(get("/api/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(orderList.size() - 1)));

        // Unfiltered lookup verifies database row retained with deleted = true
        Order retained = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(retained.isDeleted()).isTrue();
    }

    @Test
    void shouldFindOrdersByCustomersId() throws Exception {
        OrderItem orderItem = orderList.getFirst().getItems().getFirst();
        mockMvc.perform(
                        get("/api/orders/customer/{id}", orderList.getFirst().getCustomerId())
                                .queryParam("page", "0")
                                .queryParam("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(orderList.size())))
                .andExpect(
                        jsonPath(
                                "$.data[0].customerId",
                                is(orderList.getFirst().getCustomerId()),
                                Long.class))
                .andExpect(
                        jsonPath(
                                "$.data[0].items[0].price",
                                is(
                                        orderItem
                                                .getProductPrice()
                                                .multiply(new BigDecimal(orderItem.getQuantity()))),
                                BigDecimal.class));
    }

    /**
     * Verifies that updating an order preserves its response structure, string IDs, and persisted
     * item details.
     */
    @Test
    @AllowDuplicateSelects(
            comment = "Reads the same order before update and again to verify persistence")
    @ExpectSelect(3)
    @ExpectJdbcBatching
    void shouldPreserveOrderStructureAfterUpdate() throws Exception {
        // Get an order from the existing list
        Order order = orderList.getFirst();
        Long orderId = order.getId();

        // Create a new request for update with modified data
        OrderRequest updateRequest =
                new OrderRequest(
                        1L,
                        List.of(
                                new OrderItemRequest(
                                        "UpdatedProduct", 15, BigDecimal.valueOf(12.99)),
                                new OrderItemRequest("SecondProduct", 5, BigDecimal.valueOf(7.50))),
                        new Address(
                                "Updated Address",
                                "Suite 123",
                                "New City",
                                "New State",
                                "54321",
                                "New Country"));

        mockProductsExistsRequest(true, "UPDATEDPRODUCT", "SECONDPRODUCT");

        // Perform the update
        mockMvc.perform(
                        put("/api/orders/{id}", orderId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(jsonMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId", is(orderId.toString())))
                .andExpect(jsonPath("$.customerId", is("1")))
                .andExpect(jsonPath("$.status", is("NEW")))
                .andExpect(jsonPath("$.deliveryAddress.addressLine1", is("Updated Address")))
                .andExpect(jsonPath("$.deliveryAddress.addressLine2", is("Suite 123")))
                .andExpect(jsonPath("$.deliveryAddress.city", is("New City")))
                .andExpect(jsonPath("$.deliveryAddress.state", is("New State")))
                .andExpect(jsonPath("$.deliveryAddress.zipCode", is("54321")))
                .andExpect(jsonPath("$.deliveryAddress.country", is("New Country")))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].productId", is("UpdatedProduct")))
                .andExpect(jsonPath("$.items[0].quantity", is(15)))
                .andExpect(jsonPath("$.items[0].productPrice").value(closeTo(12.99, 0.01)))
                .andExpect(jsonPath("$.items[0].price").value(closeTo(194.85, 0.01)))
                .andExpect(jsonPath("$.items[1].productId", is("SecondProduct")))
                .andExpect(jsonPath("$.items[1].quantity", is(5)))
                .andExpect(jsonPath("$.items[1].productPrice").value(closeTo(7.50, 0.01)))
                .andExpect(jsonPath("$.items[1].price").value(closeTo(37.50, 0.01)))
                .andExpect(jsonPath("$.totalPrice").value(closeTo(232.35, 0.01)))
                .andExpect(jsonPath("$.createdDate", notNullValue()))
                .andExpect(jsonPath("$.createdDate", endsWith("Z")));

        // Verify that the database was updated properly
        Order updatedOrder = orderRepository.findOrderById(orderId).orElseThrow();
        assertThat(updatedOrder.getDeliveryAddress().addressLine1()).isEqualTo("Updated Address");
        assertThat(updatedOrder.getDeliveryAddress().city()).isEqualTo("New City");
        assertThat(updatedOrder.getItems()).hasSize(2);

        // Verify items are updated properly
        boolean foundUpdatedProduct = false;
        boolean foundSecondProduct = false;

        for (OrderItem item : updatedOrder.getItems()) {
            if (item.getProductCode().equals("UpdatedProduct")) {
                foundUpdatedProduct = true;
                assertThat(item.getQuantity()).isEqualTo(15);
                assertThat(item.getProductPrice()).isEqualByComparingTo(BigDecimal.valueOf(12.99));
            } else if (item.getProductCode().equals("SecondProduct")) {
                foundSecondProduct = true;
                assertThat(item.getQuantity()).isEqualTo(5);
                assertThat(item.getProductPrice()).isEqualByComparingTo(BigDecimal.valueOf(7.50));
            }
        }

        assertThat(foundUpdatedProduct).isTrue();
        assertThat(foundSecondProduct).isTrue();
    }

    /**
     * Verifies that keyword search returns an order with a matching delivery address.
     *
     * @throws Exception if the mock HTTP request fails
     */
    @Test
    void shouldSearchOrdersByKeyword() throws Exception {
        mockMvc.perform(
                        request(HttpMethod.QUERY, "/api/orders/search")
                                .param("term", "Junit Address")
                                .param("mode", "keyword")
                                .param("page", "0")
                                .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(
                        jsonPath(
                                "$.data[0].deliveryAddress.addressLine1",
                                containsString("Junit Address")));
    }

    /**
     * Verifies that similarity search accepts a misspelled term and returns a successful array
     * response.
     *
     * @throws Exception if the mock HTTP request fails
     */
    @Test
    void shouldSearchOrdersBySimilarity() throws Exception {
        mockMvc.perform(
                        request(HttpMethod.QUERY, "/api/orders/search")
                                .param("term", "Junit Adress")
                                .param("mode", "similarity")
                                .param("page", "0")
                                .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }
}

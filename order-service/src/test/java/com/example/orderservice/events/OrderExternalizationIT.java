/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.common.dto.OrderDto;
import com.example.orderservice.common.AbstractIntegrationTest;
import com.example.orderservice.config.TestKafkaListenerConfig.CapturedOrderRecord;
import com.example.orderservice.model.Address;
import com.example.orderservice.model.request.OrderItemRequest;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.utils.AppConstants;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quickperf.sql.annotation.ExpectDelete;
import org.quickperf.sql.annotation.ExpectInsert;
import org.quickperf.sql.annotation.ExpectSelect;
import org.quickperf.sql.annotation.ExpectUpdate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class OrderExternalizationIT extends AbstractIntegrationTest {

    @BeforeEach
    void setUp() {
        testKafkaListenerConfig.reset();
        orderItemRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        jdbcTemplate.execute("DELETE FROM jobrunr_jobs");
    }

    @Test
    @ExpectSelect(9) // order, order_items, jobrunr_jobs polling
    @ExpectInsert(3) // order, order_items, jobrunr_jobs
    @ExpectUpdate(3) // jobrunr_jobs, jobrunr_backgroundjobservers
    @ExpectDelete(2) // jobrunr_jobs cleanup
    void shouldExternalizeOrderCreatedEventToKafka() throws Exception {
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
                        .andReturn();

        Long orderId =
                jsonMapper
                        .readValue(
                                mvcResult.getResponse().getContentAsString(), OrderResponse.class)
                        .orderId();

        // Verify Kafka message shape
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

        // Verify JobRunr Outbox Event Publication
        await().atMost(Duration.ofSeconds(15))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    Integer count =
                            jdbcTemplate.queryForObject(
                                    "SELECT count(*) FROM jobrunr_jobs WHERE state = 'SUCCEEDED' AND jobsignature LIKE '%externalize%'",
                                    Integer.class);
                    assertThat(count).isGreaterThanOrEqualTo(1);
                });
    }

    @Test
    @ExpectSelect(11) // order, order_items, jobrunr_jobs polling
    @ExpectInsert(3) // order, order_items, jobrunr_jobs
    @ExpectUpdate(4) // jobrunr_jobs, jobrunr_backgroundjobservers
    @ExpectDelete(1)
    void shouldPropagateRetailTenantThroughOutboxAndKafkaStreamsSagaJoin() throws Exception {
        OrderRequest orderRequest =
                new OrderRequest(
                        2L,
                        List.of(new OrderItemRequest("RetailProduct", 2, BigDecimal.TEN)),
                        new Address(
                                "Retail Addr1", "Suite 2", "city", "state", "zipCode", "country"));
        mockProductsExistsRequest(true, "RETAILPRODUCT");

        MvcResult mvcResult =
                mockMvc.perform(
                                post("/api/orders")
                                        .header("X-Tenant-Id", "retail")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(jsonMapper.writeValueAsString(orderRequest)))
                        .andExpect(status().isCreated())
                        .andReturn();

        Long orderId =
                jsonMapper
                        .readValue(
                                mvcResult.getResponse().getContentAsString(), OrderResponse.class)
                        .orderId();

        CapturedOrderRecord outboxRecord =
                await().atMost(Duration.ofSeconds(15))
                        .pollInterval(Duration.ofMillis(500))
                        .until(
                                () ->
                                        testKafkaListenerConfig.getRecordByOrderIdAndStatus(
                                                orderId, "NEW"),
                                Optional::isPresent)
                        .orElseThrow();

        assertThat(outboxRecord.tenantId()).isEqualTo("retail");
        OrderDto newOrder = outboxRecord.order();

        ProducerRecord<String, byte[]> paymentRecord =
                new ProducerRecord<>(
                        AppConstants.PAYMENT_ORDERS_TOPIC,
                        String.valueOf(orderId),
                        toJsonBytes(newOrder.withStatusAndSource("ACCEPT", "PAYMENT")));
        paymentRecord.headers().add("X-Tenant-Id", "retail".getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(paymentRecord).get();

        ProducerRecord<String, byte[]> stockRecord =
                new ProducerRecord<>(
                        AppConstants.STOCK_ORDERS_TOPIC,
                        String.valueOf(orderId),
                        toJsonBytes(newOrder.withStatusAndSource("ACCEPT", "INVENTORY")));
        stockRecord.headers().add("X-Tenant-Id", "retail".getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(stockRecord).get();

        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> {
                    mockMvc.perform(
                                    get("/api/orders/{id}", orderId)
                                            .header("X-Tenant-Id", "retail"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("CONFIRMED"));

                    Optional<CapturedOrderRecord> confirmedRecord =
                            testKafkaListenerConfig.getRecordByOrderIdAndStatus(
                                    orderId, "CONFIRMED");
                    assertThat(confirmedRecord)
                            .isPresent()
                            .hasValueSatisfying(
                                    record -> assertThat(record.tenantId()).isEqualTo("retail"));
                });

        // Default tenant must remain isolated from the retail order
        mockMvc.perform(get("/api/orders/{id}", orderId)).andExpect(status().isNotFound());
    }
}

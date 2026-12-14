/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.config.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.repositories.OrderRepository;
import com.example.orderservice.services.OrderManageService;
import com.example.orderservice.utils.AppConstants;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.test.TestRecord;
import org.junit.jupiter.api.Test;

class KafkaStreamsConfigTest {
    @Test
    void latePaymentAndStockDoNotRepublishConfirmation() {
        var repository = mock(OrderRepository.class);
        var persisted = new Order();
        persisted.setStatus(OrderStatus.CONFIRMED);
        when(repository.updateOrderStatusAndSourceById(any(), any(), any())).thenReturn(1, 0);
        when(repository.findById(1L)).thenReturn(Optional.of(persisted));
        var registry = new SimpleMeterRegistry();
        try {
            var config =
                    new KafkaStreamsConfig(
                            new OrderManageService(repository, registry), new TenantProperties());
            var builder = new StreamsBuilder();
            try (var serde = config.orderDtoSerde()) {
                config.stream(builder, serde);
                var properties = new Properties();
                properties.put(StreamsConfig.APPLICATION_ID_CONFIG, "late-response-test");
                properties.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
                try (var driver = new TopologyTestDriver(builder.build(), properties)) {
                    var payments =
                            driver.createInputTopic(
                                    AppConstants.PAYMENT_ORDERS_TOPIC,
                                    Serdes.String().serializer(),
                                    serde.serializer());
                    var stocks =
                            driver.createInputTopic(
                                    AppConstants.STOCK_ORDERS_TOPIC,
                                    Serdes.String().serializer(),
                                    serde.serializer());
                    var orders =
                            driver.createOutputTopic(
                                    AppConstants.ORDERS_TOPIC,
                                    Serdes.String().deserializer(),
                                    serde.deserializer());
                    var payment = new OrderDto(1L, 2L, "ACCEPT", "PAYMENT", List.of(), "first");
                    var stock = payment.withStatusAndSource("ACCEPT", "INVENTORY");
                    payments.pipeInput("1", payment);
                    stocks.pipeInput("1", stock);
                    var result = orders.readKeyValue();
                    assertThat(result.key).isEqualTo("1");
                    assertThat(result.value)
                            .isEqualTo(stock.withStatusAndSource("CONFIRMED", null));
                    assertThat(orders.isEmpty()).isTrue();

                    payments.pipeInput("1", payment);
                    assertThat(orders.isEmpty()).isTrue();
                    stocks.pipeInput("1", stock);
                    assertThat(orders.isEmpty()).isTrue();
                    stocks.pipeInput("1", stock.withStatusAndSource("REJECT", "INVENTORY"));
                    assertThat(orders.isEmpty()).isTrue();
                    assertThat(registry.counter("orders_completed").count()).isEqualTo(1);
                    assertThat(registry.counter("orders_failed").count()).isZero();
                }
            }
        } finally {
            registry.close();
        }
    }

    @Test
    void joinsOnlyMatchingAttemptsAndRestoresOrderKey() {
        var manager = mock(OrderManageService.class);
        var config = new KafkaStreamsConfig(manager, new TenantProperties());
        var builder = new StreamsBuilder();
        try (var serde = config.orderDtoSerde()) {
            config.stream(builder, serde);
            var properties = new Properties();
            properties.put(StreamsConfig.APPLICATION_ID_CONFIG, "attempt-test");
            properties.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
            try (var driver = new TopologyTestDriver(builder.build(), properties)) {
                var payments =
                        driver.createInputTopic(
                                AppConstants.PAYMENT_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var stocks =
                        driver.createInputTopic(
                                AppConstants.STOCK_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var orders =
                        driver.createOutputTopic(
                                AppConstants.ORDERS_TOPIC,
                                Serdes.String().deserializer(),
                                serde.deserializer());
                var payment = new OrderDto(1L, 2L, "ACCEPT", "PAYMENT", List.of(), "first");
                var stock = payment.withStatusAndSource("ACCEPT", "INVENTORY");
                payments.pipeInput("1", payment);
                stocks.pipeInput("1", stock.withAttemptId("second"));
                stocks.pipeInput("1", stock.withAttemptId(null));
                payments.pipeInput("1", payment.withAttemptId(null));
                assertThat(orders.isEmpty()).isTrue();
                verifyNoInteractions(manager);

                when(manager.confirm(payment, stock))
                        .thenReturn(stock.withStatusAndSource("CONFIRMED", null));
                stocks.pipeInput("1", stock);
                var result = orders.readKeyValue();
                assertThat(result.key).isEqualTo("1");
                assertThat(result.value.attemptId()).isEqualTo("first");
                verify(manager).confirm(payment, stock);
                assertThat(orders.isEmpty()).isTrue();
            }
        }
    }

    @Test
    void bindsTenantContextAndPropagatesTenantHeaderOnMatchingJoin() {
        var manager = mock(OrderManageService.class);
        var tenantProperties = new TenantProperties();
        tenantProperties.setDefaultTenant("default");
        var config = new KafkaStreamsConfig(manager, tenantProperties);
        var builder = new StreamsBuilder();
        try (var serde = config.orderDtoSerde()) {
            config.stream(builder, serde);
            var properties = new Properties();
            properties.put(StreamsConfig.APPLICATION_ID_CONFIG, "matching-tenant-test");
            properties.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
            try (var driver = new TopologyTestDriver(builder.build(), properties)) {
                var payments =
                        driver.createInputTopic(
                                AppConstants.PAYMENT_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var stocks =
                        driver.createInputTopic(
                                AppConstants.STOCK_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var orders =
                        driver.createOutputTopic(
                                AppConstants.ORDERS_TOPIC,
                                Serdes.String().deserializer(),
                                serde.deserializer());

                var payment = new OrderDto(10L, 2L, "ACCEPT", "PAYMENT", List.of(), "attempt-1");
                var stock = payment.withStatusAndSource("ACCEPT", "INVENTORY");
                var observedTenant = new AtomicReference<Optional<String>>();
                when(manager.confirm(payment, stock))
                        .thenAnswer(invocation -> {
                            observedTenant.set(TenantContext.getTenantId());
                            return stock.withStatusAndSource("CONFIRMED", null);
                        });

                payments.pipeInput(
                        new TestRecord<>("10", payment, tenantHeaders(tenantProperties, "retail")));
                stocks.pipeInput(
                        new TestRecord<>("10", stock, tenantHeaders(tenantProperties, "retail")));

                TestRecord<String, OrderDto> output = orders.readRecord();
                assertThat(output.key()).isEqualTo("10");
                assertThat(output.value().status()).isEqualTo("CONFIRMED");
                Header tenantHeader = output.headers().lastHeader(tenantProperties.getHeaderName());
                assertThat(tenantHeader).isNotNull();
                assertThat(new String(tenantHeader.value(), StandardCharsets.UTF_8))
                        .isEqualTo("retail");
                assertThat(observedTenant.get()).contains("retail");
                assertThat(TenantContext.getTenantId()).isEmpty();
                assertThat(orders.isEmpty()).isTrue();
            }
        }
    }

    @Test
    void dropsMismatchedTenantsWithoutConfirmingOrShuttingDownTopology() {
        var manager = mock(OrderManageService.class);
        var tenantProperties = new TenantProperties();
        tenantProperties.setDefaultTenant("default");
        var config = new KafkaStreamsConfig(manager, tenantProperties);
        var builder = new StreamsBuilder();
        try (var serde = config.orderDtoSerde()) {
            config.stream(builder, serde);
            var properties = new Properties();
            properties.put(StreamsConfig.APPLICATION_ID_CONFIG, "mismatched-tenant-test");
            properties.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
            try (var driver = new TopologyTestDriver(builder.build(), properties)) {
                var payments =
                        driver.createInputTopic(
                                AppConstants.PAYMENT_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var stocks =
                        driver.createInputTopic(
                                AppConstants.STOCK_ORDERS_TOPIC,
                                Serdes.String().serializer(),
                                serde.serializer());
                var orders =
                        driver.createOutputTopic(
                                AppConstants.ORDERS_TOPIC,
                                Serdes.String().deserializer(),
                                serde.deserializer());

                var payment = new OrderDto(1L, 2L, "ACCEPT", "PAYMENT", List.of(), "attempt-1");
                var stock = payment.withStatusAndSource("ACCEPT", "INVENTORY");

                // Explicit tenant mismatch between payment-orders and stock-orders
                payments.pipeInput(
                        new TestRecord<>("1", payment, tenantHeaders(tenantProperties, "retail")));
                stocks.pipeInput(
                        new TestRecord<>("1", stock, tenantHeaders(tenantProperties, "tenant-b")));

                // Explicit tenant vs missing tenant header (falls back to "default")
                var payment2 = new OrderDto(2L, 2L, "ACCEPT", "PAYMENT", List.of(), "attempt-2");
                var stock2 = payment2.withStatusAndSource("ACCEPT", "INVENTORY");
                payments.pipeInput(
                        new TestRecord<>("2", payment2, tenantHeaders(tenantProperties, "retail")));
                stocks.pipeInput("2", stock2);

                assertThat(orders.isEmpty()).isTrue();
                verifyNoInteractions(manager);

                // Subsequent matching-tenant pair still processes cleanly
                var payment3 = new OrderDto(3L, 2L, "ACCEPT", "PAYMENT", List.of(), "attempt-3");
                var stock3 = payment3.withStatusAndSource("ACCEPT", "INVENTORY");
                when(manager.confirm(payment3, stock3))
                        .thenReturn(stock3.withStatusAndSource("CONFIRMED", null));
                payments.pipeInput(
                        new TestRecord<>("3", payment3, tenantHeaders(tenantProperties, "retail")));
                stocks.pipeInput(
                        new TestRecord<>("3", stock3, tenantHeaders(tenantProperties, "retail")));

                TestRecord<String, OrderDto> output = orders.readRecord();
                assertThat(output.key()).isEqualTo("3");
                assertThat(output.value().status()).isEqualTo("CONFIRMED");
                verify(manager).confirm(payment3, stock3);
                assertThat(orders.isEmpty()).isTrue();
            }
        }
    }

    @Test
    void usesExplicitInternalNamesIsolatedFromLegacyOrderDtoTopology() {
        var config = new KafkaStreamsConfig(mock(OrderManageService.class), new TenantProperties());
        var builder = new StreamsBuilder();
        try (var serde = config.orderDtoSerde()) {
            config.stream(builder, serde);
            String topologyDescription = builder.build().describe().toString();
            assertThat(topologyDescription)
                    .contains("payment-orders-by-attempt-tenant-repartition")
                    .contains("stock-orders-by-attempt-tenant-repartition")
                    .contains("order-saga-tenant-join-this-join-store")
                    .contains("order-saga-tenant-join-other-join-store")
                    .doesNotContain("KSTREAM-KEY-SELECT-0000000002-repartition")
                    .doesNotContain("KSTREAM-KEY-SELECT-0000000005-repartition")
                    .doesNotContain("KSTREAM-JOINTHIS-0000000014-store")
                    .doesNotContain("KSTREAM-JOINOTHER-0000000015-store");
        }
    }

    private static RecordHeaders tenantHeaders(TenantProperties properties, String tenantId) {
        RecordHeaders headers = new RecordHeaders();
        headers.add(properties.getHeaderName(), tenantId.getBytes(StandardCharsets.UTF_8));
        return headers;
    }
}

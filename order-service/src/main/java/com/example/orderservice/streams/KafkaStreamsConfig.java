/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.streams;

import static com.example.orderservice.utils.AppConstants.ORDERS_TOPIC;
import static com.example.orderservice.utils.AppConstants.PAYMENT_ORDERS_TOPIC;
import static com.example.orderservice.utils.AppConstants.RECOVER_DLQ_TOPIC;
import static com.example.orderservice.utils.AppConstants.STOCK_ORDERS_TOPIC;

import com.example.common.dto.OrderDto;
import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantException;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import com.example.orderservice.services.OrderManageService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.JoinWindows;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Printed;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.Repartitioned;
import org.apache.kafka.streams.kstream.StreamJoined;
import org.apache.kafka.streams.processor.api.FixedKeyProcessor;
import org.apache.kafka.streams.processor.api.FixedKeyProcessorContext;
import org.apache.kafka.streams.processor.api.FixedKeyRecord;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.kafka.autoconfigure.KafkaConfigBuilder;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.streams.RecoveringDeserializationExceptionHandler;
import org.springframework.kafka.support.serializer.JacksonJsonSerde;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
@EnableKafkaStreams
class KafkaStreamsConfig {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    private final OrderManageService orderManageService;
    private final TenantProperties tenantProperties;

    KafkaStreamsConfig(OrderManageService orderManageService, TenantProperties tenantProperties) {
        this.orderManageService = orderManageService;
        this.tenantProperties = tenantProperties;
    }

    /**
     * Configures Kafka Streams state logging, deserialization recovery, exactly-once processing,
     * timeouts, caching, and metrics.
     *
     * @param deadLetterPublishingRecoverer recoverer for records that fail deserialization
     * @return customizer applied to the Kafka Streams factory bean
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    StreamsBuilderFactoryBeanConfigurer configurer(
            DeadLetterPublishingRecoverer deadLetterPublishingRecoverer) {
        return factoryBean -> {
            factoryBean.setStateListener((newState, oldState) ->
                    log.info("Kafka Streams state transition from {} to {}", oldState, newState));

            Properties streamsConfiguration = factoryBean.getStreamsConfiguration();
            Assert.notNull(streamsConfiguration, "streamsConfiguration must not be null");

            // Enhanced error handling
            streamsConfiguration.put(
                    StreamsConfig.DESERIALIZATION_EXCEPTION_HANDLER_CLASS_CONFIG,
                    RecoveringDeserializationExceptionHandler.class.getName());
            streamsConfiguration.put(
                    RecoveringDeserializationExceptionHandler.RECOVERER,
                    deadLetterPublishingRecoverer);

            // Performance and reliability optimizations
            streamsConfiguration.put(StreamsConfig.REQUEST_TIMEOUT_MS_CONFIG, "60000");
            streamsConfiguration.put(StreamsConfig.COMMIT_INTERVAL_MS_CONFIG, "1000");
            streamsConfiguration.put(
                    StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);

            // Memory management
            streamsConfiguration.put(
                    StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, "10485760"); // 10MB

            // Enhanced monitoring
            streamsConfiguration.put(StreamsConfig.METRICS_RECORDING_LEVEL_CONFIG, "INFO");

            log.info("Kafka Streams configured with enhanced error handling and monitoring");
        };
    }

    @Bean
    DeadLetterPublishingRecoverer deadLetterPublishingRecoverer(KafkaProperties properties) {
        Map<String, Object> props = KafkaConfigBuilder.of(properties).producer().build();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);

        DefaultKafkaProducerFactory<byte[], byte[]> factory =
                new DefaultKafkaProducerFactory<>(props);

        return new DeadLetterPublishingRecoverer(
                new KafkaTemplate<>(factory),
                (record, ex) -> new TopicPartition(RECOVER_DLQ_TOPIC, -1));
    }

    @Bean
    Serde<@NonNull OrderDto> orderDtoSerde() {
        return new JacksonJsonSerde<>(OrderDto.class).noTypeInfo();
    }

    /**
     * Registers a join of payment and inventory responses for the same order and attempt, with a
     * maximum timestamp difference of 30 seconds and a 30-second grace period. Publishes non-null
     * confirmation results to the orders topic keyed by order ID.
     *
     * @return the original payment stream, before correlation and joining
     */
    @Bean
    KStream<String, OrderDto> stream(
            StreamsBuilder kafkaStreamBuilder, Serde<@NonNull OrderDto> orderSerde) {

        // Log important config information for troubleshooting
        log.info(
                "Starting Kafka Stream configuration. This might help diagnose Spring Boot 3.4.0 issues");

        KStream<String, OrderDto> paymentStream =
                kafkaStreamBuilder.stream(
                        PAYMENT_ORDERS_TOPIC, Consumed.with(Serdes.String(), orderSerde));
        Serde<@NonNull TenantOrder> tenantOrderSerde =
                new JacksonJsonSerde<>(TenantOrder.class).noTypeInfo();

        correlateByAttempt(paymentStream, "payment-orders", tenantOrderSerde)
                .join(
                        correlateByAttempt(
                                kafkaStreamBuilder.stream(
                                        STOCK_ORDERS_TOPIC,
                                        Consumed.with(Serdes.String(), orderSerde)),
                                "stock-orders",
                                tenantOrderSerde),
                        this::confirmForMatchingTenant,
                        JoinWindows.ofTimeDifferenceAndGrace(
                                Duration.ofSeconds(30), Duration.ofSeconds(30)),
                        StreamJoined.with(Serdes.String(), tenantOrderSerde, tenantOrderSerde)
                                .withName("order-saga-tenant")
                                .withStoreName("order-saga-tenant-join"))
                .filter((key, tenantOrder) -> tenantOrder != null && tenantOrder.order() != null)
                .process(TenantHeaderPublishingProcessor::new)
                .peek((k, o) -> log.debug("Output of Stream : {} for key :{}", o, k))
                .to(ORDERS_TOPIC, Produced.with(Serdes.String(), orderSerde));

        paymentStream.print(Printed.toSysOut());

        return paymentStream;
    }

    /**
     * Drops null orders, missing order IDs, and null or blank attempt IDs, captures each record's
     * validated tenant header into {@link TenantOrder}, and repartitions the stream by {@code
     * tenantId:orderId:attemptId} into an explicitly named topic so {@link TenantOrder} records
     * stay isolated from legacy {@link OrderDto}-formatted internal topics.
     */
    private KStream<String, TenantOrder> correlateByAttempt(
            KStream<String, OrderDto> stream,
            String branchName,
            Serde<@NonNull TenantOrder> tenantOrderSerde) {
        // Legacy responses cannot be correlated safely; NEW orders will be retried with an ID.
        return stream.filter((key, order) ->
                        order != null
                                && order.orderId() != null
                                && order.attemptId() != null
                                && !order.attemptId().isBlank())
                .processValues(TenantExtractingProcessor::new)
                .filter((key, tenantOrder) -> tenantOrder != null)
                .selectKey((key, tenantOrder) ->
                        (tenantOrder.tenantId() != null ? tenantOrder.tenantId() : "")
                                + ":"
                                + tenantOrder.order().orderId()
                                + ":"
                                + tenantOrder.order().attemptId())
                .repartition(
                        Repartitioned.with(Serdes.String(), tenantOrderSerde)
                                .withName(branchName + "-by-attempt-tenant"));
    }

    private @Nullable TenantOrder confirmForMatchingTenant(TenantOrder payment, TenantOrder stock) {
        if (!Objects.equals(payment.tenantId(), stock.tenantId())) {
            log.warn(
                    "Skipping order {} attempt {} due to mismatched tenants: payment={}, stock={}",
                    payment.order().orderId(),
                    payment.order().attemptId(),
                    payment.tenantId(),
                    stock.tenantId());
            return null;
        }
        String tenantId = payment.tenantId();
        OrderDto confirmed =
                tenantId == null
                        ? orderManageService.confirm(payment.order(), stock.order())
                        : TenantContext.callWithTenant(
                                tenantId,
                                () -> orderManageService.confirm(payment.order(), stock.order()));
        return confirmed == null ? null : new TenantOrder(confirmed, tenantId);
    }

    private @Nullable String resolveRecordTenant(Headers headers) {
        Header header = headers.lastHeader(tenantProperties.getHeaderName());
        String candidate =
                header != null && header.value() != null
                        ? new String(header.value(), StandardCharsets.UTF_8)
                        : null;
        return TenantValidator.resolveAndValidate(candidate, tenantProperties);
    }

    /**
     * Captures the resolved tenant header on an incoming {@link OrderDto} before repartitioning and
     * windowed joining, where raw Kafka record headers are not stored in join state stores.
     */
    record TenantOrder(OrderDto order, @Nullable String tenantId) {}

    private final class TenantExtractingProcessor
            implements FixedKeyProcessor<String, OrderDto, TenantOrder> {

        private @Nullable FixedKeyProcessorContext<String, TenantOrder> context;

        @Override
        public void init(FixedKeyProcessorContext<String, TenantOrder> context) {
            this.context = context;
        }

        @Override
        public void process(FixedKeyRecord<String, OrderDto> record) {
            String tenantId;
            try {
                tenantId = resolveRecordTenant(record.headers());
            } catch (TenantException ex) {
                log.warn(
                        "Dropping order {} attempt {} due to invalid tenant header: {}",
                        record.value().orderId(),
                        record.value().attemptId(),
                        ex.getMessage());
                return;
            }
            Assert.state(context != null, "Processor context must be initialized");
            context.forward(record.withValue(new TenantOrder(record.value(), tenantId)));
        }
    }

    private final class TenantHeaderPublishingProcessor
            implements Processor<String, TenantOrder, String, OrderDto> {

        private @Nullable ProcessorContext<String, OrderDto> context;

        @Override
        public void init(ProcessorContext<String, OrderDto> context) {
            this.context = context;
        }

        @Override
        public void process(Record<String, TenantOrder> record) {
            Assert.state(context != null, "Processor context must be initialized");
            TenantOrder tenantOrder = record.value();
            OrderDto order = tenantOrder.order();
            Headers headers = new RecordHeaders(record.headers().toArray());
            String headerName = tenantProperties.getHeaderName();
            headers.remove(headerName);
            if (tenantOrder.tenantId() != null) {
                headers.add(headerName, tenantOrder.tenantId().getBytes(StandardCharsets.UTF_8));
            }
            context.forward(
                    record.withKey(order.orderId().toString())
                            .withValue(order)
                            .withHeaders(headers));
        }
    }
}

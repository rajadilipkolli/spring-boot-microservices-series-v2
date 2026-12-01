/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantException;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.data.TenantCurrentIdentifierResolver;
import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
import com.example.common.multitenancy.data.TenantJooqExecuteListener;
import com.example.common.multitenancy.data.TenantSqlSessionHelper;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.jooq.ExecuteContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;

class TenantKafkaAndDataTest {

    @Test
    void kafkaProducerAndConsumerPropagateTenantHeader() {
        TenantProperties props = new TenantProperties();
        props.setStrict(true);
        TenantKafkaProducerInterceptor producerInterceptor =
                new TenantKafkaProducerInterceptor(props);

        ProducerRecord<Object, Object> outbound = new ProducerRecord<>("orders", "key", "value");
        TenantContext.runWithTenant("acme", () -> producerInterceptor.onSend(outbound));
        assertThat(outbound.headers().lastHeader("X-Tenant-Id").value())
                .isEqualTo("acme".getBytes(StandardCharsets.UTF_8));

        ConsumerRecord<String, String> inbound =
                new ConsumerRecord<>("orders", 0, 0L, "key", "value");
        inbound.headers().add("X-Tenant-Id", "acme".getBytes(StandardCharsets.UTF_8));

        AtomicReference<String> observed = new AtomicReference<>();
        TenantKafkaSupport.runWithRecordTenant(
                inbound, props, () -> observed.set(TenantContext.getRequiredTenantId()));
        assertThat(observed.get()).isEqualTo("acme");

        ConsumerRecord<String, String> missingHeaderRecord =
                new ConsumerRecord<>("orders", 0, 1L, "key", "value");
        assertThatThrownBy(() ->
                        TenantKafkaSupport.callWithRecordTenant(
                                missingHeaderRecord, props, () -> "ok"))
                .isInstanceOf(TenantException.class);
    }

    @Test
    void sqlSessionHelperAndDataComponentsApplyTenant() throws Exception {
        TenantProperties props = new TenantProperties();
        props.setRlsEnabled(true);
        props.setDefaultTenant("fallback");

        assertThat(TenantSqlSessionHelper.buildSetLocalSql(props, "acme"))
                .isEqualTo("SET LOCAL app.current_tenant = 'acme'");

        props.setRlsSettingName("invalid; DROP TABLE x");
        assertThatThrownBy(() -> TenantSqlSessionHelper.buildSetLocalSql(props, "acme"))
                .isInstanceOf(TenantException.class);
        props.setRlsSettingName("app.current_tenant");

        List<String> executedSql = new ArrayList<>();
        Statement statement =
                (Statement)
                        Proxy.newProxyInstance(
                                Statement.class.getClassLoader(),
                                new Class<?>[] {Statement.class},
                                (proxy, method, args) -> {
                                    if ("execute".equals(method.getName()) && args != null) {
                                        executedSql.add((String) args[0]);
                                        return true;
                                    }
                                    return false;
                                });
        Connection connection =
                (Connection)
                        Proxy.newProxyInstance(
                                Connection.class.getClassLoader(),
                                new Class<?>[] {Connection.class},
                                (proxy, method, args) ->
                                        switch (method.getName()) {
                                            case "createStatement" -> statement;
                                            case "getAutoCommit" -> false;
                                            default -> null;
                                        });
        ExecuteContext executeContext =
                (ExecuteContext)
                        Proxy.newProxyInstance(
                                ExecuteContext.class.getClassLoader(),
                                new Class<?>[] {ExecuteContext.class},
                                (proxy, method, args) ->
                                        "connection".equals(method.getName()) ? connection : null);

        TenantJooqExecuteListener listener = new TenantJooqExecuteListener(props);
        TenantContext.runWithTenant("acme", () -> listener.executeStart(executeContext));

        assertThat(executedSql).containsExactly("SET LOCAL app.current_tenant = 'acme'");

        TenantCurrentIdentifierResolver resolver = new TenantCurrentIdentifierResolver(props);
        assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("fallback");
        props.setStrict(true);
        assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("fallback");
        props.setAllowedTenants(Set.of("acme"));
        assertThatThrownBy(resolver::resolveCurrentTenantIdentifier)
                .isInstanceOf(TenantException.class);
        props.setDefaultTenant(null);
        assertThatThrownBy(resolver::resolveCurrentTenantIdentifier)
                .isInstanceOf(TenantException.class);
        props.setStrict(false);
        assertThatThrownBy(resolver::resolveCurrentTenantIdentifier)
                .isInstanceOf(TenantException.class);
        props.setAllowedTenants(Set.of());
        assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("default");
        assertThat(resolver.validateExistingCurrentSessions()).isTrue();
        TenantContext.runWithTenant(
                "acme",
                () -> assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("acme"));
    }

    @Test
    @DisabledInNativeImage
    void autoConfiguredKafkaTemplateSendsTenantHeader() {
        String topic = "tenant-events";
        try (var broker = new KafkaContainer("apache/kafka-native:4.4.0")) {
            broker.start();
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    KafkaAutoConfiguration.class,
                                    TenantKafkaAutoConfiguration.class))
                    .withPropertyValues(
                            "spring.kafka.bootstrap-servers=" + broker.getBootstrapServers(),
                            "app.multitenancy.header-name=X-Custom-Tenant")
                    .withBean(NewTopic.class, () -> new NewTopic(topic, 1, (short) 1))
                    .run(context -> {
                        @SuppressWarnings("unchecked")
                        var template =
                                (KafkaTemplate<String, String>)
                                        context.getBean(KafkaTemplate.class);
                        TenantContext.callWithTenant(
                                "acme",
                                () ->
                                        template.send(topic, "key", "value")
                                                .get(10, TimeUnit.SECONDS));
                        try (var consumer =
                                new KafkaConsumer<>(
                                        Map.of(
                                                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                                                broker.getBootstrapServers()),
                                        new StringDeserializer(),
                                        new StringDeserializer())) {
                            var partitions = List.of(new TopicPartition(topic, 0));
                            consumer.assign(partitions);
                            consumer.seekToBeginning(partitions);
                            assertThat(consumer.poll(Duration.ofSeconds(10)))
                                    .singleElement()
                                    .satisfies(record ->
                                            assertThat(
                                                            record.headers()
                                                                    .lastHeader("X-Custom-Tenant")
                                                                    .value())
                                                    .isEqualTo(
                                                            "acme"
                                                                    .getBytes(
                                                                            StandardCharsets
                                                                                    .UTF_8)));
                        }
                    });
        }
    }

    @Test
    @DisabledInNativeImage
    void kafkaAndDataAutoConfigurationsRegisterBeans() {
        new ApplicationContextRunner()
                .withConfiguration(
                        AutoConfigurations.of(
                                TenantKafkaAutoConfiguration.class,
                                TenantDataAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(TenantKafkaProducerInterceptor.class);
                    assertThat(context).hasSingleBean(TenantCurrentIdentifierResolver.class);
                    assertThat(context).hasSingleBean(TenantJooqExecuteListener.class);
                    Map<String, Object> settings = new HashMap<>();
                    context.getBean(HibernatePropertiesCustomizer.class).customize(settings);
                    assertThat(settings)
                            .containsEntry(
                                    "hibernate.tenant_identifier_resolver",
                                    context.getBean(TenantCurrentIdentifierResolver.class));
                });
    }
}

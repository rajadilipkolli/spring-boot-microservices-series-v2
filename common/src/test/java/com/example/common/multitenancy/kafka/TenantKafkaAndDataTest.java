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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.jooq.ExecuteContext;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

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
                                        "createStatement".equals(method.getName())
                                                ? statement
                                                : null);
        ExecuteContext executeContext =
                (ExecuteContext)
                        Proxy.newProxyInstance(
                                ExecuteContext.class.getClassLoader(),
                                new Class<?>[] {ExecuteContext.class},
                                (proxy, method, args) ->
                                        "connection".equals(method.getName()) ? connection : null);

        TenantJooqExecuteListener listener = new TenantJooqExecuteListener(props);
        TenantContext.runWithTenant("acme", () -> listener.start(executeContext));

        assertThat(executedSql).containsExactly("SET LOCAL app.current_tenant = 'acme'");

        TenantCurrentIdentifierResolver resolver = new TenantCurrentIdentifierResolver(props);
        assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("fallback");
        assertThat(resolver.validateExistingCurrentSessions()).isTrue();
        TenantContext.runWithTenant(
                "acme",
                () -> assertThat(resolver.resolveCurrentTenantIdentifier()).isEqualTo("acme"));
    }

    @Test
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
                });
    }
}

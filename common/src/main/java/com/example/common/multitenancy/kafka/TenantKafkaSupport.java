/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.kafka;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;

/**
 * Helpers for extracting and binding {@link TenantContext} from incoming Kafka {@link
 * ConsumerRecord} headers around {@code @KafkaListener} execution.
 */
public final class TenantKafkaSupport {

    private TenantKafkaSupport() {}

    /**
     * Extracts the tenant header from {@code record}, validates it against {@code properties}, and
     * runs {@code action} with {@link TenantContext} bound if a tenant is resolved.
     *
     * @param record incoming Kafka record
     * @param properties multitenancy configuration
     * @param action listener logic to execute
     */
    public static void runWithRecordTenant(
            ConsumerRecord<?, ?> record, TenantProperties properties, Runnable action) {
        String tenantId = extractAndValidate(record, properties);
        if (tenantId == null) {
            action.run();
            return;
        }
        TenantContext.runWithTenant(tenantId, action);
    }

    /**
     * Extracts the tenant header from {@code record}, validates it against {@code properties}, and
     * invokes {@code supplier} with {@link TenantContext} bound if a tenant is resolved.
     *
     * @param record incoming Kafka record
     * @param properties multitenancy configuration
     * @param supplier listener logic to execute
     * @param <T> return type
     * @return supplier result
     */
    public static <T> T callWithRecordTenant(
            ConsumerRecord<?, ?> record, TenantProperties properties, Supplier<T> supplier) {
        String tenantId = extractAndValidate(record, properties);
        if (tenantId == null) {
            return supplier.get();
        }
        return TenantContext.callWithTenant(tenantId, supplier::get);
    }

    private static @Nullable String extractAndValidate(
            ConsumerRecord<?, ?> record, TenantProperties properties) {
        Header header = record.headers().lastHeader(properties.getHeaderName());
        String candidate =
                header != null && header.value() != null
                        ? new String(header.value(), StandardCharsets.UTF_8)
                        : null;
        return TenantValidator.resolveAndValidate(candidate, properties);
    }
}

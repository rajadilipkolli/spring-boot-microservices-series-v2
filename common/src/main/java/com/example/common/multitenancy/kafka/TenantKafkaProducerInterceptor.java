/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.kafka;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.kafka.clients.producer.ProducerInterceptor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.jspecify.annotations.Nullable;

/**
 * Kafka {@link ProducerInterceptor} that attaches the active {@link TenantContext} identifier to
 * outgoing {@link ProducerRecord} headers if not already present.
 */
public class TenantKafkaProducerInterceptor implements ProducerInterceptor<Object, Object> {

    static final String TENANT_PROPERTIES_CONFIG =
            TenantKafkaProducerInterceptor.class.getName() + ".properties";

    private TenantProperties properties = new TenantProperties();

    public TenantKafkaProducerInterceptor() {}

    public TenantKafkaProducerInterceptor(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public ProducerRecord<Object, Object> onSend(ProducerRecord<Object, Object> record) {
        String headerName = properties.getHeaderName();
        if (record.headers().lastHeader(headerName) == null) {
            TenantContext.getTenantId()
                    .ifPresent(tenantId ->
                            record.headers()
                                    .add(headerName, tenantId.getBytes(StandardCharsets.UTF_8)));
        }
        return record;
    }

    @Override
    public void onAcknowledgement(
            @Nullable RecordMetadata metadata, @Nullable Exception exception) {
        // No-op
    }

    @Override
    public void close() {
        // No-op
    }

    @Override
    public void configure(Map<String, ?> configs) {
        if (configs.get(TENANT_PROPERTIES_CONFIG) instanceof TenantProperties tenantProperties) {
            this.properties = tenantProperties;
        }
    }
}

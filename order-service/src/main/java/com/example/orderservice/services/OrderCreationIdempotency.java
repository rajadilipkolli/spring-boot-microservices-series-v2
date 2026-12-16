/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.data.TenantCurrentIdentifierResolver;
import com.example.orderservice.model.response.OrderResponse;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class OrderCreationIdempotency {

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final TenantCurrentIdentifierResolver tenantResolver;

    OrderCreationIdempotency(JdbcTemplate jdbc, JsonMapper jsonMapper, TenantProperties tenants) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.tenantResolver = new TenantCurrentIdentifierResolver(tenants);
    }

    // Runs in the same transaction as the order and its outbox publication. A concurrent
    // insert waits for that transaction, then either claims the key or reads the committed result.
    OrderResponse createOrReplay(String key, Supplier<OrderResponse> createOrder) {
        String tenant = tenantResolver.resolveCurrentTenantIdentifier();
        int claimed =
                jdbc.update(
                        """
                        INSERT INTO order_creation_keys (tenant_id, key_digest)
                        VALUES (?, sha256(convert_to(?, 'UTF8')))
                        ON CONFLICT (tenant_id, key_digest) DO NOTHING
                        """,
                        tenant,
                        key);
        if (claimed == 0) {
            String response =
                    jdbc.queryForObject(
                            """
                            SELECT response FROM order_creation_keys
                            WHERE tenant_id = ? AND key_digest = sha256(convert_to(?, 'UTF8'))
                            """,
                            String.class,
                            tenant,
                            key);
            return jsonMapper.readValue(response, OrderResponse.class);
        }

        OrderResponse response = createOrder.get();
        jdbc.update(
                """
                UPDATE order_creation_keys SET response = ?
                WHERE tenant_id = ? AND key_digest = sha256(convert_to(?, 'UTF8'))
                """,
                jsonMapper.writeValueAsString(response),
                tenant,
                key);
        return response;
    }
}

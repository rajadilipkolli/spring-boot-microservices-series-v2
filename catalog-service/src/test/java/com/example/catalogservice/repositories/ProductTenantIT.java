/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.catalogservice.common.AbstractIntegrationTest;
import com.example.catalogservice.entities.OutboxEvent;
import com.example.common.multitenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

class ProductTenantIT extends AbstractIntegrationTest {

    @Autowired DatabaseClient database;

    @Autowired ReactiveTransactionManager transactions;

    @Test
    void repositoryReadsOnlyTheBoundTenant() {
        queryCounter.reset();
        assertThat(visibleCodes().contextWrite(TenantContext.withReactorContext("shop-a")).block())
                .containsExactly("tenant-probe-a");
        assertThat(visibleCodes().contextWrite(TenantContext.withReactorContext("shop-b")).block())
                .containsExactly("tenant-probe-b");
        assertThat(visibleCodes().block()).isEmpty();
        assertThat(queryCounter.insertCount()).isEqualTo(3);
        assertThat(queryCounter.updateCount()).isZero();
        assertThat(queryCounter.deleteCount()).isZero();
    }

    @Test
    void outboxRlsFailsClosedForRuntimeRoleWhileClaimHelperWorks() {
        queryCounter.reset();
        UUID eventId = UUID.randomUUID();
        List<String> directVisible =
                TransactionalOperator.create(transactions)
                        .execute(status -> {
                            status.setRollbackOnly();
                            return database.sql(
                                            """
                                            INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, payload, status, created_at, tenant_id)
                                            VALUES (:id, 'Product', 'P-RLS', 'ProductCreated', '{"productCode":"P-RLS"}', 'PENDING', NOW(), 'shop-a')
                                            """)
                                    .bind("id", eventId)
                                    .then()
                                    .then(database.sql("SET LOCAL ROLE app_runtime").then())
                                    .thenMany(
                                            outboxEventRepository
                                                    .findById(eventId)
                                                    .map(OutboxEvent::getTenantId))
                                    .collectList();
                        })
                        .single()
                        .block();
        assertThat(directVisible).isEmpty();

        List<String> claimedTenants =
                TransactionalOperator.create(transactions)
                        .execute(status -> {
                            status.setRollbackOnly();
                            return database.sql(
                                            """
                                            INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, payload, status, created_at, tenant_id)
                                            VALUES (:id, 'Product', 'P-RLS-CLAIM', 'ProductCreated', '{"productCode":"P-RLS-CLAIM"}', 'PENDING', NOW(), 'shop-a')
                                            """)
                                    .bind("id", eventId)
                                    .then()
                                    .then(database.sql("SET LOCAL ROLE app_runtime").then())
                                    .thenMany(
                                            outboxEventRepository
                                                    .claimPendingEvents(10)
                                                    .map(OutboxEvent::getTenantId))
                                    .collectList();
                        })
                        .single()
                        .block();
        assertThat(claimedTenants).contains("shop-a");
        assertThat(queryCounter.insertCount()).isEqualTo(2);
        assertThat(queryCounter.updateCount()).isZero();
        assertThat(queryCounter.deleteCount()).isZero();
    }

    private Mono<List<String>> visibleCodes() {
        // Testcontainers connects as superuser. Switch to app_runtime to exercise RLS.
        return TransactionalOperator.create(transactions)
                .execute(status -> {
                    status.setRollbackOnly();
                    return database.sql(
                                    """
                                    INSERT INTO products (id, product_code, product_name, tenant_id) VALUES
                                    (-100, 'tenant-probe-a', 'A', 'shop-a'),
                                    (-101, 'tenant-probe-b', 'B', 'shop-b')
                                    """)
                            .then()
                            .then(database.sql("SET LOCAL ROLE app_runtime").then())
                            .thenMany(productRepository.findAllById(List.of(-100L, -101L)))
                            .map(product -> product.getProductCode())
                            .collectList();
                })
                .single();
    }
}

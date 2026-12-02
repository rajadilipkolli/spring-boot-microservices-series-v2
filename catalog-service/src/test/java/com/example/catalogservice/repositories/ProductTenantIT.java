/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.catalogservice.common.AbstractIntegrationTest;
import com.example.common.multitenancy.TenantContext;
import java.util.List;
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
        assertThat(visibleCodes().contextWrite(TenantContext.withReactorContext("shop-a")).block())
                .containsExactly("tenant-probe-a");
        assertThat(visibleCodes().contextWrite(TenantContext.withReactorContext("shop-b")).block())
                .containsExactly("tenant-probe-b");
        assertThat(visibleCodes().block()).isEmpty();
    }

    private Mono<List<String>> visibleCodes() {
        // Testcontainers connects as superuser. Switch to an ordinary role to exercise RLS.
        return TransactionalOperator.create(transactions)
                .execute(status -> {
                    status.setRollbackOnly();
                    return database.sql("CREATE ROLE catalog_tenant_reader")
                            .then()
                            .then(
                                    database.sql(
                                                    "GRANT SELECT ON products TO catalog_tenant_reader")
                                            .then())
                            .then(
                                    database.sql(
                                                    """
                                                    INSERT INTO products (id, product_code, product_name, tenant_id) VALUES
                                                    (-100, 'tenant-probe-a', 'A', 'shop-a'),
                                                    (-101, 'tenant-probe-b', 'B', 'shop-b')
                                                    """)
                                            .then())
                            .then(database.sql("SET LOCAL ROLE catalog_tenant_reader").then())
                            .thenMany(productRepository.findAllById(List.of(-100L, -101L)))
                            .map(product -> product.getProductCode())
                            .collectList();
                })
                .single();
    }
}

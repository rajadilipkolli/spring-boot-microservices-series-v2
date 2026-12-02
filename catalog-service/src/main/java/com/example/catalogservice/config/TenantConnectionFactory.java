/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.config;

import com.example.common.multitenancy.TenantContext;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Result;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.r2dbc.connection.DelegatingConnectionFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Binds the subscriber's tenant on every checkout, including reuse of a pooled connection. */
@Component
class TenantConnectionFactory implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!(bean instanceof ConnectionFactory factory)) {
            return bean;
        }
        return new DelegatingConnectionFactory(factory) {
            @Override
            public Mono<? extends Connection> create() {
                return Mono.deferContextual(ctx -> {
                    String tenant = TenantContext.getFromReactorContext(ctx).orElse("");
                    return Mono.usingWhen(
                            super.create(),
                            connection ->
                                    Flux.from(
                                                    connection
                                                            .createStatement(
                                                                    "SELECT set_config('app.current_tenant', $1, false)")
                                                            .bind(0, tenant)
                                                            .execute())
                                            .flatMap(Result::getRowsUpdated)
                                            .then(Mono.just(connection)),
                            connection -> Mono.empty(), // The caller now owns this checkout.
                            (connection, error) -> Mono.from(connection.close()),
                            connection -> Mono.from(connection.close()));
                });
            }
        };
    }
}

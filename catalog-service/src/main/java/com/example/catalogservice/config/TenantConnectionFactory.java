/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.config;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Result;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.r2dbc.connection.DelegatingConnectionFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Binds the subscriber's tenant on every checkout, including reuse of a pooled connection, and
 * resets the session tenant setting when closing the connection back to the pool.
 */
@Component
class TenantConnectionFactory implements BeanPostProcessor {

    private static final String SET_CONFIG_SQL =
            "SELECT set_config('app.current_tenant', $1, false)";

    private final ObjectProvider<TenantProperties> propertiesProvider;

    TenantConnectionFactory(ObjectProvider<TenantProperties> propertiesProvider) {
        this.propertiesProvider = propertiesProvider;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!(bean instanceof ConnectionFactory factory)) {
            return bean;
        }
        return new DelegatingConnectionFactory(factory) {
            @Override
            public Mono<? extends Connection> create() {
                return Mono.deferContextual(ctx -> {
                    TenantProperties properties = propertiesProvider.getIfAvailable();
                    if (properties != null
                            && (!properties.isEnabled() || !properties.isRlsEnabled())) {
                        return super.create();
                    }
                    String tenant = TenantContext.getFromReactorContext(ctx).orElse("");
                    return Mono.usingWhen(
                            super.create(),
                            connection ->
                                    applyTenant(connection, tenant)
                                            .thenReturn(wrapForResetOnClose(connection)),
                            connection -> Mono.empty(), // The caller now owns this checkout.
                            (connection, error) -> resetAndClose(connection),
                            TenantConnectionFactory::resetAndClose);
                });
            }
        };
    }

    private static Mono<Void> applyTenant(Connection connection, String tenant) {
        return Flux.from(connection.createStatement(SET_CONFIG_SQL).bind(0, tenant).execute())
                .flatMap(Result::getRowsUpdated)
                .then();
    }

    private static Mono<Void> resetAndClose(Connection connection) {
        return applyTenant(connection, "").onErrorComplete().then(Mono.from(connection.close()));
    }

    private static Connection wrapForResetOnClose(Connection delegate) {
        return (Connection)
                Proxy.newProxyInstance(
                        Connection.class.getClassLoader(),
                        new Class<?>[] {Connection.class},
                        (proxy, method, args) -> {
                            if ("close".equals(method.getName())
                                    && (args == null || args.length == 0)) {
                                return resetAndClose(delegate);
                            }
                            try {
                                return method.invoke(delegate, args);
                            } catch (InvocationTargetException ex) {
                                throw ex.getCause();
                            }
                        });
    }
}

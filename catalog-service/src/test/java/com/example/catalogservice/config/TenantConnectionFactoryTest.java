/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.common.multitenancy.TenantContext;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;
import reactor.core.publisher.Mono;

class TenantConnectionFactoryTest {

    @ParameterizedTest
    @CsvSource({"false,true", "true,false"})
    void shouldLeaveConnectionFactoryUntouchedWhenEitherFeatureIsDisabled(
            String multitenancy, String rls) {
        var environment =
                new MockEnvironment()
                        .withProperty("app.multitenancy.enabled", multitenancy)
                        .withProperty("app.multitenancy.rls-enabled", rls);
        var factory = mock(ConnectionFactory.class);

        assertThat(
                        new TenantConnectionFactory(environment)
                                .postProcessAfterInitialization(factory, "connectionFactory"))
                .isSameAs(factory);
    }

    @Test
    void shouldBindAndResetTenantWhenRlsIsEnabled() {
        var environment =
                new MockEnvironment().withProperty("app.multitenancy.rls-enabled", "true");
        var factory = mock(ConnectionFactory.class);
        var connection = mock(Connection.class);
        var statement = mock(Statement.class);
        when(factory.create()).thenAnswer(invocation -> Mono.just(connection));
        when(connection.createStatement("SELECT set_config('app.current_tenant', $1, false)"))
                .thenReturn(statement);
        when(statement.bind(0, "tenant-a")).thenReturn(statement);
        when(statement.bind(0, "")).thenReturn(statement);
        when(statement.execute()).thenAnswer(invocation -> Mono.empty());
        when(connection.close()).thenReturn(Mono.empty());

        var wrapped =
                (ConnectionFactory)
                        new TenantConnectionFactory(environment)
                                .postProcessAfterInitialization(factory, "connectionFactory");
        Mono.from(wrapped.create())
                .flatMap(checkout -> Mono.from(checkout.close()))
                .contextWrite(TenantContext.withReactorContext("tenant-a"))
                .block();

        var statements = inOrder(statement, connection);
        statements.verify(statement).bind(0, "tenant-a");
        statements.verify(statement).bind(0, "");
        statements.verify(connection).close();
    }
}

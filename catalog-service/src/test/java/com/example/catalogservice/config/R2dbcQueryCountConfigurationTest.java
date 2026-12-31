/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

class R2dbcQueryCountConfigurationTest {

    @Test
    void shouldWrapConnectionFactoryAndCountExecutedQueries() {
        var counter = new QueryCounter();
        var postProcessor = new R2dbcQueryCountConfiguration.QueryCountBeanPostProcessor(counter);
        var rawFactory =
                ConnectionFactories.get("r2dbc:h2:mem:///querycounttest;DB_CLOSE_DELAY=-1");
        var wrapped =
                (ConnectionFactory)
                        postProcessor.postProcessAfterInitialization(
                                rawFactory, "connectionFactory");

        assertThat(wrapped).isNotSameAs(rawFactory);

        Mono.usingWhen(
                        wrapped.create(),
                        conn ->
                                Flux.from(
                                                conn.createStatement(
                                                                "CREATE TABLE items (id INT PRIMARY KEY, name VARCHAR(50))")
                                                        .execute())
                                        .thenMany(
                                                conn.createStatement(
                                                                "INSERT INTO items (id, name) VALUES (1, 'a')")
                                                        .execute())
                                        .thenMany(
                                                conn.createStatement(
                                                                "SELECT id, name FROM items WHERE id = 1")
                                                        .execute())
                                        .thenMany(
                                                conn.createStatement(
                                                                "UPDATE items SET name = 'b' WHERE id = 1")
                                                        .execute())
                                        .thenMany(
                                                conn.createStatement(
                                                                "DELETE FROM items WHERE id = 1")
                                                        .execute())
                                        .then(),
                        conn -> Mono.from(conn.close()))
                .block();

        assertThat(counter.queryCount()).isEqualTo(5);
        assertThat(counter.selectCount()).isEqualTo(1);
        assertThat(counter.insertCount()).isEqualTo(1);
        assertThat(counter.updateCount()).isEqualTo(1);
        assertThat(counter.deleteCount()).isEqualTo(1);
        assertThat(counter.getQueries()).hasSize(5);

        counter.reset();
        assertThat(counter.queryCount()).isZero();
        assertThat(counter.selectCount()).isZero();
        assertThat(counter.insertCount()).isZero();
        assertThat(counter.updateCount()).isZero();
        assertThat(counter.deleteCount()).isZero();
        assertThat(counter.getQueries()).isEmpty();
    }
}

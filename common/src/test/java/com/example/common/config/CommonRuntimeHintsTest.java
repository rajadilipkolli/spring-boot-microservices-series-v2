/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.common.dto.OrderDto;
import com.example.common.dto.PagedResult;
import com.example.common.dto.ProductDto;
import com.example.common.kafka.dlt.DltRecordPayload;
import com.example.common.multitenancy.kafka.TenantKafkaProducerInterceptor;
import com.example.common.tsid.TsidFactorySupplier;
import org.apache.kafka.clients.producer.ProducerInterceptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.TypeHint;
import org.springframework.aot.hint.TypeReference;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.data.domain.Page;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

@DisabledInNativeImage
class CommonRuntimeHintsTest {

    private final CommonRuntimeHints registrar = new CommonRuntimeHints();

    @Test
    void registersPagedResultAndProductDtoWhenSpringDataPresent() {
        RuntimeHints hints = new RuntimeHints();
        registrar.registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.reflection().onType(PagedResult.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(ProductDto.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(OrderDto.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(OrderDto.OrderItemDto.class))
                .accepts(hints);
        assertThat(hints.reflection().typeHints())
                .map(TypeHint::getType)
                .containsExactlyInAnyOrder(
                        TypeReference.of(PagedResult.class),
                        TypeReference.of(ProductDto.class),
                        TypeReference.of(OrderDto.class),
                        TypeReference.of(OrderDto.OrderItemDto.class),
                        TypeReference.of(DltRecordPayload.class),
                        TypeReference.of(TsidFactorySupplier.class),
                        TypeReference.of(TenantKafkaProducerInterceptor.class),
                        TypeReference.of(Jwt.class),
                        TypeReference.of(JwtDecoder.class),
                        TypeReference.of(ReactiveJwtDecoder.class),
                        TypeReference.of(OidcUser.class),
                        TypeReference.of(SecurityContextHolder.class),
                        TypeReference.of(ReactiveSecurityContextHolder.class));
        assertThat(RuntimeHintsPredicates.resource().forResource("schema-processed-messages.sql"))
                .accepts(hints);
        assertThat(hints.proxies().jdkProxyHints()).isEmpty();
    }

    @Test
    void omitsHintsForAbsentOptionalDependencies() {
        RuntimeHints hints = new RuntimeHints();
        ClassLoader filteredLoader =
                new FilteredClassLoader(
                        Page.class,
                        ProducerInterceptor.class,
                        Jwt.class,
                        JwtDecoder.class,
                        ReactiveJwtDecoder.class,
                        OidcUser.class,
                        SecurityContextHolder.class,
                        ReactiveSecurityContextHolder.class);
        registrar.registerHints(hints, filteredLoader);

        assertThat(RuntimeHintsPredicates.reflection().onType(PagedResult.class)).rejects(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(ProductDto.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(OrderDto.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(OrderDto.OrderItemDto.class))
                .accepts(hints);
        assertThat(hints.reflection().typeHints())
                .map(TypeHint::getType)
                .containsExactlyInAnyOrder(
                        TypeReference.of(ProductDto.class),
                        TypeReference.of(OrderDto.class),
                        TypeReference.of(OrderDto.OrderItemDto.class),
                        TypeReference.of(DltRecordPayload.class),
                        TypeReference.of(TsidFactorySupplier.class));
        assertThat(RuntimeHintsPredicates.resource().forResource("schema-processed-messages.sql"))
                .accepts(hints);
        assertThat(hints.proxies().jdkProxyHints()).isEmpty();
    }
}

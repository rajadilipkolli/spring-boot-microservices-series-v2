/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.config;

import com.example.common.dto.OrderDto;
import com.example.common.dto.ProductDto;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.util.ClassUtils;

/**
 * Registers runtime reflection hints for common cross-cutting DTOs serialized/deserialized with
 * Jackson and includes the JDBC idempotency schema resource. Logging classes and aspects do not
 * require reflection hints, and Java serialization hints are not registered. Consuming services are
 * responsible for registering reflection hints for their specific {@code PagedResult<T>} element
 * types.
 */
public class CommonRuntimeHints implements RuntimeHintsRegistrar {

    /**
     * Registers reflection access to declared constructors, methods, and fields of {@code
     * PagedResult} (if Spring Data's {@code Page} is on the classpath), {@link ProductDto}, {@link
     * OrderDto}, and {@link OrderDto.OrderItemDto} for native images. Also registers constructor
     * access for {@code TsidFactorySupplier} when Hypersistence TSID is on the classpath.
     *
     * @param hints registry to update
     * @param classLoader classLoader to inspect for optional dependencies
     */
    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        if (ClassUtils.isPresent("org.springframework.data.domain.Page", classLoader)) {
            hints.reflection()
                    .registerType(
                            TypeReference.of("com.example.common.dto.PagedResult"),
                            MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                            MemberCategory.INVOKE_DECLARED_METHODS,
                            MemberCategory.ACCESS_DECLARED_FIELDS);
        }
        hints.reflection()
                .registerType(
                        ProductDto.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS);
        hints.reflection()
                .registerType(
                        OrderDto.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS);
        hints.reflection()
                .registerType(
                        OrderDto.OrderItemDto.class,
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS);
        hints.reflection()
                .registerType(
                        TypeReference.of("com.example.common.kafka.dlt.DltRecordPayload"),
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_DECLARED_METHODS,
                        MemberCategory.ACCESS_DECLARED_FIELDS);
        hints.resources().registerPattern("schema-processed-messages.sql");
        // TenantJwtSupport checks these optional classes by name at runtime.
        hints.reflection()
                .registerTypeIfPresent(classLoader, "org.springframework.security.oauth2.jwt.Jwt")
                .registerTypeIfPresent(
                        classLoader, "org.springframework.security.oauth2.jwt.JwtDecoder")
                .registerTypeIfPresent(
                        classLoader, "org.springframework.security.oauth2.jwt.ReactiveJwtDecoder")
                .registerTypeIfPresent(
                        classLoader, "org.springframework.security.oauth2.core.oidc.user.OidcUser")
                .registerTypeIfPresent(
                        classLoader,
                        "org.springframework.security.core.context.SecurityContextHolder")
                .registerTypeIfPresent(
                        classLoader,
                        "org.springframework.security.core.context.ReactiveSecurityContextHolder");
        if (ClassUtils.isPresent(
                "org.apache.kafka.clients.producer.ProducerInterceptor", classLoader)) {
            hints.reflection()
                    .registerType(
                            TypeReference.of(
                                    "com.example.common.multitenancy.kafka.TenantKafkaProducerInterceptor"),
                            MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS);
        }
        if (ClassUtils.isPresent("io.hypersistence.tsid.TSID", classLoader)) {
            hints.reflection()
                    .registerType(
                            TypeReference.of("com.example.common.tsid.TsidFactorySupplier"),
                            MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
        }
    }
}

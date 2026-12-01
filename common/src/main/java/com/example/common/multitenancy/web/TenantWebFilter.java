/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantException;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Reactive {@link WebFilter} that resolves the tenant identifier (preferring a verified JWT claim
 * over the configured HTTP header), strips/overwrites any untrusted header when a JWT claim is
 * present, and propagates the tenant ID in Reactor {@link reactor.util.context.Context}.
 */
public class TenantWebFilter implements WebFilter, Ordered {

    private final TenantProperties properties;

    public TenantWebFilter(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public @NonNull Mono<Void> filter(
            @NonNull ServerWebExchange exchange, @NonNull WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (path.startsWith("/actuator")) {
            return chain.filter(exchange);
        }

        String headerName = properties.getHeaderName();
        String headerTenant = exchange.getRequest().getHeaders().getFirst(headerName);

        return TenantJwtSupport.extractFromReactiveSecurityContext(properties.getJwtClaimName())
                .map(jwtTenant -> new Resolution(jwtTenant, true))
                .switchIfEmpty(Mono.just(new Resolution(headerTenant, false)))
                .flatMap(resolution -> {
                    String tenantId;
                    try {
                        tenantId =
                                TenantValidator.resolveAndValidate(
                                        resolution.candidate(), properties);
                    } catch (TenantException ex) {
                        return writeError(exchange, ex.getMessage());
                    }

                    if (tenantId == null) {
                        return chain.filter(exchange);
                    }

                    ServerWebExchange targetExchange = exchange;
                    if (resolution.fromJwt()) {
                        ServerHttpRequest mutatedRequest =
                                exchange.getRequest()
                                        .mutate()
                                        .headers(headers -> headers.set(headerName, tenantId))
                                        .build();
                        targetExchange = exchange.mutate().request(mutatedRequest).build();
                    }

                    return chain.filter(targetExchange)
                            .contextWrite(TenantContext.withReactorContext(tenantId));
                });
    }

    private static Mono<Void> writeError(ServerWebExchange exchange, String detail) {
        exchange.getResponse().setStatusCode(HttpStatus.BAD_REQUEST);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        byte[] bytes =
                ("{\"title\":\"Invalid Tenant\",\"status\":400,\"detail\":\""
                                + detail.replace("\"", "\\\"")
                                + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private record Resolution(String candidate, boolean fromJwt) {}
}

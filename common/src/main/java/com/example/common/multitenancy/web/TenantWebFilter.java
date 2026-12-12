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
import io.micrometer.context.ContextRegistry;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Hooks;
import reactor.core.publisher.Mono;

/**
 * Reactive {@link WebFilter} that resolves the tenant identifier (preferring a verified JWT claim
 * over the configured HTTP header), strips/overwrites any untrusted header when a JWT claim is
 * present, and propagates the tenant ID in Reactor {@link reactor.util.context.Context}.
 */
public class TenantWebFilter implements WebFilter, Ordered {

    private final TenantProperties properties;
    private final boolean jwtEnabled;

    static {
        // Reactor restores this MDC entry around callbacks, including after thread switches.
        ContextRegistry.getInstance()
                .registerThreadLocalAccessor(
                        TenantContext.REACTOR_CONTEXT_KEY,
                        () -> MDC.get(TenantContext.MDC_KEY),
                        tenant -> MDC.put(TenantContext.MDC_KEY, tenant),
                        () -> MDC.remove(TenantContext.MDC_KEY));
        Hooks.enableAutomaticContextPropagation();
    }

    public TenantWebFilter(TenantProperties properties) {
        this(properties, false);
    }

    TenantWebFilter(TenantProperties properties, boolean jwtEnabled) {
        this.properties = properties;
        this.jwtEnabled = jwtEnabled;
    }

    @Override
    public int getOrder() {
        // Spring Security's WebFilterChainProxy is ordered at -100.
        return 0;
    }

    @Override
    public @NonNull Mono<Void> filter(
            @NonNull ServerWebExchange exchange, @NonNull WebFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        if (path.equals("/actuator") || path.startsWith("/actuator/")) {
            return chain.filter(exchange);
        }

        String headerName = properties.getHeaderName();
        String headerTenant = exchange.getRequest().getHeaders().getFirst(headerName);

        return TenantJwtSupport.extractFromReactiveSecurityContext(properties.getJwtClaimName())
                .map(jwtTenant -> new Resolution(jwtTenant, true))
                .defaultIfEmpty(new Resolution(jwtEnabled ? null : headerTenant, false))
                .flatMap(resolution -> {
                    if (resolution.fromJwt() && resolution.candidate().isBlank()) {
                        return writeError(exchange, "Missing required tenant claim");
                    }
                    String tenantId;
                    try {
                        tenantId =
                                TenantValidator.resolveAndValidate(
                                        resolution.candidate(), properties);
                    } catch (TenantException ex) {
                        return writeError(exchange, ex.getMessage());
                    }

                    ServerWebExchange targetExchange = exchange;
                    if (resolution.fromJwt() || jwtEnabled) {
                        ServerHttpRequest mutatedRequest =
                                exchange.getRequest()
                                        .mutate()
                                        .headers(headers -> {
                                            headers.remove(headerName);
                                            if (resolution.fromJwt()) {
                                                headers.set(headerName, tenantId);
                                            }
                                        })
                                        .build();
                        targetExchange = exchange.mutate().request(mutatedRequest).build();
                    }

                    if (tenantId == null) {
                        return chain.filter(targetExchange);
                    }
                    ServerWebExchange scopedExchange = targetExchange;
                    return Mono.defer(() -> chain.filter(scopedExchange))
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

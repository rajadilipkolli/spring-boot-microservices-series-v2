/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import org.jspecify.annotations.NonNull;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;

/**
 * {@link ExchangeFilterFunction} that propagates the active tenant identifier from Reactor {@link
 * reactor.util.context.Context} onto outbound {@link
 * org.springframework.web.reactive.function.client.WebClient} requests.
 */
public class TenantWebClientFilter implements ExchangeFilterFunction {

    private final TenantProperties properties;

    public TenantWebClientFilter(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public @NonNull Mono<ClientResponse> filter(
            @NonNull ClientRequest request, @NonNull ExchangeFunction next) {
        return Mono.deferContextual(ctx -> {
            String headerName = properties.getHeaderName();
            var tenantId = TenantContext.getFromReactorContext(ctx);
            if (tenantId.isPresent() && !request.headers().containsHeader(headerName)) {
                ClientRequest mutated =
                        ClientRequest.from(request).header(headerName, tenantId.get()).build();
                return next.exchange(mutated);
            }
            return next.exchange(request);
        });
    }
}

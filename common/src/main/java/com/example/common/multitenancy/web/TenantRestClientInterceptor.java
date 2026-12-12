/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.io.IOException;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * {@link ClientHttpRequestInterceptor} that propagates the active {@link TenantContext} on outbound
 * {@link org.springframework.web.client.RestClient} requests.
 */
public class TenantRestClientInterceptor implements ClientHttpRequestInterceptor {

    private final TenantProperties properties;

    public TenantRestClientInterceptor(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    public @NonNull ClientHttpResponse intercept(
            @NonNull HttpRequest request,
            byte @NonNull [] body,
            @NonNull ClientHttpRequestExecution execution)
            throws IOException {
        TenantContext.getTenantId()
                .ifPresent(
                        tenantId -> request.getHeaders().set(properties.getHeaderName(), tenantId));
        return execution.execute(request, body);
    }
}

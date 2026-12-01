/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;

class TenantWebMultitenancyTest {

    @Test
    void servletFilterBindsTenantAndRejectsInvalidInStrictMode() throws Exception {
        TenantProperties props = new TenantProperties();
        props.setStrict(true);
        TenantServletFilter filter = new TenantServletFilter(props);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/orders");
        req.addHeader("X-Tenant-Id", "acme");
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<String> observed = new AtomicReference<>();

        filter.doFilter(
                req,
                res,
                (request, response) -> observed.set(TenantContext.getTenantId().orElse("missing")));

        assertThat(observed.get()).isEqualTo("acme");
        assertThat(TenantContext.getTenantId()).isEmpty();

        MockHttpServletRequest missingReq = new MockHttpServletRequest("GET", "/api/orders");
        MockHttpServletResponse missingRes = new MockHttpServletResponse();
        filter.doFilter(missingReq, missingRes, new MockFilterChain());
        assertThat(missingRes.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(missingRes.getContentAsString()).contains("Invalid Tenant");

        MockHttpServletRequest actuatorReq = new MockHttpServletRequest("GET", "/actuator/health");
        assertThat(filter.shouldNotFilter(actuatorReq)).isTrue();
    }

    @Test
    void restClientInterceptorPropagatesTenantHeader() throws IOException {
        TenantProperties props = new TenantProperties();
        TenantRestClientInterceptor interceptor = new TenantRestClientInterceptor(props);
        MockClientHttpRequest request =
                new MockClientHttpRequest(HttpMethod.GET, "http://localhost/test");
        ClientHttpResponse mockResponse =
                new MockClientHttpResponse(
                        new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)),
                        HttpStatus.OK);
        ClientHttpRequestExecution execution = (req, body) -> mockResponse;

        TenantContext.runWithTenant(
                "acme",
                () -> {
                    try {
                        interceptor.intercept(request, new byte[0], execution);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });

        assertThat(request.getHeaders().getFirst("X-Tenant-Id")).isEqualTo("acme");
    }

    @Test
    void reactiveWebFilterPrefersJwtClaimAndOverwritesSpoofedHeader() {
        TenantProperties props = new TenantProperties();
        props.setStrict(true);
        TenantWebFilter filter = new TenantWebFilter(props);

        MockServerWebExchange exchange =
                MockServerWebExchange.from(
                        MockServerHttpRequest.get("/catalog/products")
                                .header("X-Tenant-Id", "spoofed-tenant")
                                .build());

        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "none")
                        .claims(claims -> claims.put("tenant_id", "jwt-tenant"))
                        .build();
        Authentication auth = new TestingAuthenticationToken(jwt, null);

        AtomicReference<String> forwardedHeader = new AtomicReference<>();
        AtomicReference<String> reactorTenant = new AtomicReference<>();

        filter.filter(
                        exchange,
                        ex ->
                                Mono.deferContextual(ctx -> {
                                    forwardedHeader.set(
                                            ex.getRequest().getHeaders().getFirst("X-Tenant-Id"));
                                    reactorTenant.set(
                                            TenantContext.getFromReactorContext(ctx).orElse(null));
                                    return Mono.empty();
                                }))
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        assertThat(forwardedHeader.get()).isEqualTo("jwt-tenant");
        assertThat(reactorTenant.get()).isEqualTo("jwt-tenant");
    }

    @Test
    void webClientFilterPropagatesFromReactorContext() {
        TenantProperties props = new TenantProperties();
        TenantWebClientFilter filter = new TenantWebClientFilter(props);
        ClientRequest request =
                ClientRequest.create(HttpMethod.GET, URI.create("http://localhost/items")).build();
        AtomicReference<HttpHeaders> captured = new AtomicReference<>();
        ClientResponse mockResponse = ClientResponse.create(HttpStatus.OK).build();

        filter.filter(
                        request,
                        req -> {
                            captured.set(req.headers());
                            return Mono.just(mockResponse);
                        })
                .contextWrite(TenantContext.withReactorContext("tenant-r"))
                .block();

        assertThat(captured.get().getFirst("X-Tenant-Id")).isEqualTo("tenant-r");
    }

    @Test
    void autoConfigurationsRegisterExpectedBeans() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TenantWebAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(TenantServletFilter.class);
                    assertThat(context).hasSingleBean(TenantRestClientInterceptor.class);
                });

        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TenantReactiveWebAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(TenantWebFilter.class);
                    assertThat(context).hasSingleBean(TenantWebClientFilter.class);
                });
    }
}

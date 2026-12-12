/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.webclient.autoconfigure.WebClientAutoConfiguration;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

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

        MockHttpServletRequest contextual =
                new MockHttpServletRequest("GET", "/shop/actuator/health");
        contextual.setContextPath("/shop");
        assertThat(filter.shouldNotFilter(contextual)).isTrue();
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
        Authentication auth = new TestingAuthenticationToken(jwt, null, "ROLE_USER");

        AtomicReference<String> forwardedHeader = new AtomicReference<>();
        AtomicReference<String> reactorTenant = new AtomicReference<>();
        AtomicReference<String> mdcTenant = new AtomicReference<>();

        filter.filter(
                        exchange,
                        ex ->
                                Mono.just(ex)
                                        .publishOn(Schedulers.single())
                                        .flatMap(request ->
                                                Mono.deferContextual(ctx -> {
                                                    forwardedHeader.set(
                                                            request.getRequest()
                                                                    .getHeaders()
                                                                    .getFirst("X-Tenant-Id"));
                                                    reactorTenant.set(
                                                            TenantContext.getFromReactorContext(ctx)
                                                                    .orElse(null));
                                                    mdcTenant.set(MDC.get(TenantContext.MDC_KEY));
                                                    return Mono.empty();
                                                })))
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        assertThat(forwardedHeader.get()).isEqualTo("jwt-tenant");
        assertThat(reactorTenant.get()).isEqualTo("jwt-tenant");
        assertThat(mdcTenant.get()).isEqualTo("jwt-tenant");
        assertThat(MDC.get(TenantContext.MDC_KEY)).isNull();
        assertThat(
                        Mono.fromCallable(() -> MDC.get(TenantContext.MDC_KEY))
                                .subscribeOn(Schedulers.single())
                                .block())
                .isNull();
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
    void reactiveFilterRejectsAuthenticatedJwtMissingTenantEvenWithDefault() {
        TenantProperties properties = new TenantProperties();
        properties.setDefaultTenant("default-tenant");
        TenantWebFilter filter = new TenantWebFilter(properties);

        for (String claim : new String[] {null, " "}) {
            var exchange =
                    MockServerWebExchange.from(
                            MockServerHttpRequest.get("/items")
                                    .header("X-Tenant-Id", "header-tenant"));
            var jwt = Jwt.withTokenValue("token").header("alg", "none").claim("sub", "user");
            if (claim != null) {
                jwt.claim("tenant_id", claim);
            }
            var auth = new TestingAuthenticationToken(jwt.build(), null, "ROLE_USER");
            filter.filter(
                            exchange,
                            ex -> Mono.error(new AssertionError("Forwarded JWT without tenant")))
                    .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                    .block();
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

    @Test
    @DisabledInNativeImage
    void autoConfiguredReactiveFilterIgnoresHeadersWhenJwtIsEnabled() {
        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TenantReactiveWebAutoConfiguration.class))
                .withBean(ReactiveJwtDecoder.class, () -> token -> Mono.error(new AssertionError()))
                .run(context -> {
                    var exchange =
                            MockServerWebExchange.from(
                                    MockServerHttpRequest.get("/items")
                                            .header("X-Tenant-Id", "header-tenant"));
                    context.getBean(TenantWebFilter.class)
                            .filter(
                                    exchange,
                                    ex -> {
                                        assertThat(
                                                        ex.getRequest()
                                                                .getHeaders()
                                                                .getFirst("X-Tenant-Id"))
                                                .isNull();
                                        return Mono.empty();
                                    })
                            .block();
                });
    }

    @Test
    void reactiveFilterTrustsHeaderWhenJwtIsDisabled() {
        var exchange =
                MockServerWebExchange.from(
                        MockServerHttpRequest.get("/items").header("X-Tenant-Id", "header-tenant"));
        new TenantWebFilter(new TenantProperties())
                .filter(
                        exchange,
                        ex ->
                                Mono.deferContextual(context -> {
                                    assertThat(TenantContext.getFromReactorContext(context))
                                            .contains("header-tenant");
                                    return Mono.empty();
                                }))
                .block();
    }

    @Test
    @DisabledInNativeImage
    void autoConfiguredBuildersPropagateTenant() {
        new WebApplicationContextRunner()
                .withConfiguration(
                        AutoConfigurations.of(
                                RestClientAutoConfiguration.class,
                                TenantWebAutoConfiguration.class))
                .run(context -> {
                    var builder = context.getBean(RestClient.Builder.class);
                    var server = MockRestServiceServer.bindTo(builder).build();
                    server.expect(requestTo("http://localhost/items"))
                            .andExpect(header("X-Tenant-Id", "rest-tenant"))
                            .andRespond(withSuccess());
                    var client = builder.build();
                    TenantContext.runWithTenant(
                            "rest-tenant",
                            () ->
                                    client.get()
                                            .uri("http://localhost/items")
                                            .retrieve()
                                            .toBodilessEntity());
                    server.verify();
                });

        new ReactiveWebApplicationContextRunner()
                .withConfiguration(
                        AutoConfigurations.of(
                                WebClientAutoConfiguration.class,
                                TenantReactiveWebAutoConfiguration.class))
                .run(context -> {
                    var captured = new AtomicReference<String>();
                    var client =
                            context.getBean(WebClient.Builder.class)
                                    .exchangeFunction(request -> {
                                        captured.set(request.headers().getFirst("X-Tenant-Id"));
                                        return Mono.just(
                                                ClientResponse.create(HttpStatus.OK).build());
                                    })
                                    .build();
                    client.get()
                            .uri("http://localhost/items")
                            .retrieve()
                            .toBodilessEntity()
                            .contextWrite(TenantContext.withReactorContext("web-tenant"))
                            .block();
                    assertThat(captured.get()).isEqualTo("web-tenant");
                });
    }

    @Test
    @DisabledInNativeImage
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

    @Test
    void servletFilterRunsAfterSpringSecurityAndExtractsJwtAndOidcClaims() throws Exception {
        TenantProperties props = new TenantProperties();
        props.setDefaultTenant("default-tenant");
        TenantServletFilter filter = new TenantServletFilter(props);
        assertThat(filter.getOrder()).isGreaterThan(-100);

        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "none")
                        .claims(claims -> claims.put("tenant_id", "jwt-tenant"))
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_USER"));
        try {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/orders");
            req.addHeader("X-Tenant-Id", "spoofed");
            MockHttpServletResponse res = new MockHttpServletResponse();
            AtomicReference<String> observed = new AtomicReference<>();
            filter.doFilter(
                    req,
                    res,
                    (request, response) -> observed.set(TenantContext.getTenantId().orElse(null)));
            assertThat(observed.get()).isEqualTo("jwt-tenant");

            Jwt missingClaimJwt =
                    Jwt.withTokenValue("token").header("alg", "none").claim("sub", "user").build();
            SecurityContextHolder.getContext()
                    .setAuthentication(
                            new TestingAuthenticationToken(missingClaimJwt, null, "ROLE_USER"));
            MockHttpServletResponse missingRes = new MockHttpServletResponse();
            filter.doFilter(req, missingRes, new MockFilterChain());
            assertThat(missingRes.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());

            OidcIdToken idToken =
                    new OidcIdToken(
                            "id-token",
                            Instant.now(),
                            Instant.now().plusSeconds(60),
                            Map.of("sub", "user", "tenant_id", "oidc-tenant"));
            DefaultOidcUser oidcUser =
                    new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_USER")), idToken);
            SecurityContextHolder.getContext()
                    .setAuthentication(new TestingAuthenticationToken(oidcUser, null, "ROLE_USER"));
            MockHttpServletResponse oidcRes = new MockHttpServletResponse();
            AtomicReference<String> oidcObserved = new AtomicReference<>();
            filter.doFilter(
                    req,
                    oidcRes,
                    (request, response) ->
                            oidcObserved.set(TenantContext.getTenantId().orElse(null)));
            assertThat(oidcObserved.get()).isEqualTo("oidc-tenant");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisabledInNativeImage
    void autoConfiguredServletFilterIgnoresHeadersWhenJwtIsEnabled() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TenantWebAutoConfiguration.class))
                .withBean(
                        JwtDecoder.class,
                        () ->
                                token -> {
                                    throw new AssertionError("Decoder not expected");
                                })
                .run(context -> {
                    MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/orders");
                    req.addHeader("X-Tenant-Id", "spoofed-header");
                    MockHttpServletResponse res = new MockHttpServletResponse();
                    AtomicReference<String> observed = new AtomicReference<>("unset");
                    context.getBean(TenantServletFilter.class)
                            .doFilter(
                                    req,
                                    res,
                                    (request, response) ->
                                            observed.set(TenantContext.getTenantId().orElse(null)));
                    assertThat(observed.get()).isNull();
                });
    }

    @Test
    void reactiveFilterSkipsActuatorUnderBasePathAndOverwritesClientHeaders() throws IOException {
        TenantProperties props = new TenantProperties();
        props.setStrict(true);
        TenantWebFilter reactiveFilter = new TenantWebFilter(props);

        var exchange =
                MockServerWebExchange.from(
                        MockServerHttpRequest.get("/catalog-service/actuator/health")
                                .contextPath("/catalog-service")
                                .build());
        AtomicReference<Boolean> forwarded = new AtomicReference<>(false);
        reactiveFilter
                .filter(
                        exchange,
                        ex -> {
                            forwarded.set(true);
                            return Mono.empty();
                        })
                .block();
        assertThat(forwarded.get()).isTrue();

        TenantRestClientInterceptor restInterceptor = new TenantRestClientInterceptor(props);
        MockClientHttpRequest restReq =
                new MockClientHttpRequest(HttpMethod.GET, "http://localhost/test");
        restReq.getHeaders().set("X-Tenant-Id", "spoofed");
        ClientHttpResponse mockResp =
                new MockClientHttpResponse(new ByteArrayInputStream(new byte[0]), HttpStatus.OK);
        TenantContext.runWithTenant(
                "verified",
                () -> {
                    try {
                        restInterceptor.intercept(restReq, new byte[0], (r, b) -> mockResp);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
        assertThat(restReq.getHeaders().getFirst("X-Tenant-Id")).isEqualTo("verified");

        TenantWebClientFilter webClientFilter = new TenantWebClientFilter(props);
        ClientRequest clientReq =
                ClientRequest.create(HttpMethod.GET, URI.create("http://localhost/items"))
                        .header("X-Tenant-Id", "spoofed")
                        .build();
        AtomicReference<HttpHeaders> captured = new AtomicReference<>();
        webClientFilter
                .filter(
                        clientReq,
                        req -> {
                            captured.set(req.headers());
                            return Mono.just(ClientResponse.create(HttpStatus.OK).build());
                        })
                .contextWrite(TenantContext.withReactorContext("verified"))
                .block();
        assertThat(captured.get().getFirst("X-Tenant-Id")).isEqualTo("verified");
    }
}

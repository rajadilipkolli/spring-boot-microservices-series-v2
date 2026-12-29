/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.api.gateway.config;

import com.example.common.security.KeycloakJwtAuthenticationConverter;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.reactive.ReactiveOAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.reactive.ReactiveOAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.firewall.ServerWebExchangeFirewall;
import org.springframework.security.web.server.firewall.StrictServerWebExchangeFirewall;

@AutoConfiguration(
        after = ReactiveOAuth2ResourceServerAutoConfiguration.class,
        before = ReactiveOAuth2ResourceServerWebSecurityAutoConfiguration.class)
@ConditionalOnWebApplication(type = Type.REACTIVE)
@EnableWebFluxSecurity
class GatewaySecurityAutoConfiguration {

    private static final Logger log =
            LoggerFactory.getLogger(GatewaySecurityAutoConfiguration.class);

    @Bean
    ServerWebExchangeFirewall allowQueryServerWebExchangeFirewall() {
        StrictServerWebExchangeFirewall firewall = new StrictServerWebExchangeFirewall();
        firewall.setAllowedHttpMethods(
                Set.of(
                        HttpMethod.GET,
                        HttpMethod.HEAD,
                        HttpMethod.POST,
                        HttpMethod.PUT,
                        HttpMethod.PATCH,
                        HttpMethod.DELETE,
                        HttpMethod.OPTIONS,
                        HttpMethod.QUERY));
        return firewall;
    }

    @Bean
    @ConditionalOnBean(ReactiveJwtDecoder.class)
    SecurityWebFilterChain springSecurityFilterChainWithJwt(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(authorize ->
                        authorize
                                .pathMatchers(
                                        "/actuator/**",
                                        "/*-service/actuator/health",
                                        "/*-service/actuator/health/**",
                                        "/*-service/actuator/info",
                                        "/v3/api-docs/**",
                                        "/*-service/v3/api-docs/**",
                                        "/*-service/v3/api-docs",
                                        "/swagger-ui/**",
                                        "/swagger-ui.html",
                                        "/webjars/**",
                                        "/fallback/**",
                                        "/")
                                .permitAll()
                                .anyExchange()
                                .authenticated())
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(keycloakJwtConverter())))
                .build();
    }

    private ReactiveJwtAuthenticationConverterAdapter keycloakJwtConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(
                new KeycloakJwtAuthenticationConverter("retailstore-webapp"));
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }

    @Bean
    @ConditionalOnMissingBean(ReactiveJwtDecoder.class)
    @ConditionalOnProperty(name = "app.security.permit-all-when-unconfigured", havingValue = "true")
    SecurityWebFilterChain springSecurityFilterChainPermitAll(ServerHttpSecurity http) {
        log.warn(
                "ReactiveJwtDecoder is absent and app.security.permit-all-when-unconfigured=true; permitting all gateway exchanges (test/local only)");
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(authorize -> authorize.anyExchange().permitAll())
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(ReactiveJwtDecoder.class)
    @ConditionalOnProperty(
            name = "app.security.permit-all-when-unconfigured",
            havingValue = "false",
            matchIfMissing = true)
    SecurityWebFilterChain springSecurityFilterChainFailClosed(ServerHttpSecurity http) {
        log.error(
                "ReactiveJwtDecoder is absent; denying gateway exchanges except liveness and readiness probes. Configure spring.security.oauth2.resourceserver.jwt.issuer-uri or jwk-set-uri.");
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(authorize ->
                        authorize
                                .pathMatchers(
                                        HttpMethod.GET,
                                        "/actuator/health/liveness",
                                        "/actuator/health/readiness")
                                .permitAll()
                                .anyExchange()
                                .denyAll())
                .build();
    }
}

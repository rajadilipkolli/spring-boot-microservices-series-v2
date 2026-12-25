/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.config;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@EnableWebSecurity
@Configuration(proxyBeanMethods = false)
public class DltSecurityConfig {
    @Bean
    SecurityFilterChain dltSecurity(HttpSecurity http, ObjectProvider<JwtDecoder> decoders)
            throws Exception {
        http.securityMatcher("/api/**")
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable());
        JwtDecoder decoder = decoders.getIfAvailable();
        if (decoder == null) {
            return http.authorizeHttpRequests(auth ->
                            auth.requestMatchers("/api/admin/dlt/**")
                                    .denyAll()
                                    .anyRequest()
                                    .permitAll())
                    .build();
        }
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            if (jwt.getClaim("resource_access") instanceof Map<?, ?> access
                    && access.get("retailstore-webapp") instanceof Map<?, ?> client
                    && client.get("roles") instanceof Collection<?> roles
                    && roles.contains("ADMIN")) {
                return List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
            }
            return List.of();
        });
        return http.authorizeHttpRequests(auth ->
                        auth.requestMatchers("/api/admin/dlt/**")
                                .hasRole("ADMIN")
                                .anyRequest()
                                .permitAll())
                .oauth2ResourceServer(server ->
                        server.jwt(
                                jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(converter)))
                .build();
    }
}

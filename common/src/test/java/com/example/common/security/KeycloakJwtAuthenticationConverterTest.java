/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakJwtAuthenticationConverterTest {

    private final KeycloakJwtAuthenticationConverter converter =
            new KeycloakJwtAuthenticationConverter("retailstore-webapp");

    @Test
    void convert_mapsRealmAndClientRolesToRolePrefix() {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .claim("azp", "retailstore-webapp")
                        .claim("realm_access", Map.of("roles", List.of("user", "offline_access")))
                        .claim(
                                "resource_access",
                                Map.of(
                                        "retailstore-webapp",
                                        Map.of("roles", List.of("ADMIN", "OPERATOR"))))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(300))
                        .build();

        Collection<GrantedAuthority> authorities = converter.convert(jwt);

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder(
                        "ROLE_USER", "ROLE_OFFLINE_ACCESS", "ROLE_ADMIN", "ROLE_OPERATOR");
    }

    @Test
    void convert_fallsBackToDefaultClientIdWhenAzpMissing() {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .claim(
                                "resource_access",
                                Map.of("retailstore-webapp", Map.of("roles", List.of("ADMIN"))))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(300))
                        .build();

        Collection<GrantedAuthority> authorities = converter.convert(jwt);

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN");
    }
}

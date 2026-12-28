/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Maps Keycloak {@code realm_access.roles} and {@code resource_access.<clientId>.roles} claims into
 * Spring Security {@code ROLE_<NAME>} {@link GrantedAuthority} instances.
 */
public class KeycloakJwtAuthenticationConverter
        implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final @Nullable String defaultClientId;

    public KeycloakJwtAuthenticationConverter() {
        this(null);
    }

    public KeycloakJwtAuthenticationConverter(@Nullable String defaultClientId) {
        this.defaultClientId = defaultClientId;
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        addRoles(authorities, extractRealmRoles(jwt));
        String clientId = jwt.getClaimAsString("azp");
        if (clientId == null || clientId.isBlank()) {
            clientId = defaultClientId;
        }
        addRoles(authorities, extractClientRoles(jwt, clientId));
        return authorities;
    }

    private Collection<?> extractRealmRoles(Jwt jwt) {
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof Map<?, ?> map && map.get("roles") instanceof Collection<?> r) {
            return r;
        }
        return Set.of();
    }

    private Collection<?> extractClientRoles(Jwt jwt, @Nullable String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return Set.of();
        }
        Object resourceAccess = jwt.getClaim("resource_access");
        if (resourceAccess instanceof Map<?, ?> access
                && access.get(clientId) instanceof Map<?, ?> client
                && client.get("roles") instanceof Collection<?> roles) {
            return roles;
        }
        return Set.of();
    }

    private void addRoles(Set<GrantedAuthority> target, Collection<?> roles) {
        for (Object role : roles) {
            if (role instanceof String roleName && !roleName.isBlank()) {
                String normalized = roleName.trim().toUpperCase(Locale.ROOT);
                String authority =
                        normalized.startsWith("ROLE_") ? normalized : "ROLE_" + normalized;
                target.add(new SimpleGrantedAuthority(authority));
            }
        }
    }
}

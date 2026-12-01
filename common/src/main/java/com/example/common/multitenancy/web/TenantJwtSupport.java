/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.ClassUtils;
import reactor.core.publisher.Mono;

/**
 * Optional Spring Security / JWT claim extraction helpers. Guarded by classpath checks so services
 * without {@code spring-security-oauth2-jose} never load security classes.
 */
final class TenantJwtSupport {

    private static final boolean JWT_PRESENT =
            ClassUtils.isPresent(
                            "org.springframework.security.oauth2.jwt.Jwt",
                            TenantJwtSupport.class.getClassLoader())
                    && ClassUtils.isPresent(
                            "org.springframework.security.core.context.SecurityContextHolder",
                            TenantJwtSupport.class.getClassLoader());

    private TenantJwtSupport() {}

    static @Nullable String extractFromServletSecurityContext(String claimName) {
        if (!JWT_PRESENT) {
            return null;
        }
        return ServletDelegate.extract(claimName);
    }

    static boolean isReactiveJwtEnabled(ListableBeanFactory beans) {
        return JWT_PRESENT && ReactiveDelegate.hasDecoder(beans);
    }

    // An empty string represents an authenticated JWT with no tenant claim.
    static Mono<String> extractFromReactiveSecurityContext(String claimName) {
        if (!JWT_PRESENT) {
            return Mono.empty();
        }
        return ReactiveDelegate.extract(claimName);
    }

    private static @Nullable String extractClaim(@Nullable Authentication auth, String claimName) {
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            Object claim = jwt.getClaim(claimName);
            return claim != null ? claim.toString() : null;
        }
        return null;
    }

    private static final class ServletDelegate {
        private static @Nullable String extract(String claimName) {
            SecurityContext context = SecurityContextHolder.getContext();
            return extractClaim(context != null ? context.getAuthentication() : null, claimName);
        }
    }

    private static final class ReactiveDelegate {
        private static boolean hasDecoder(ListableBeanFactory beans) {
            return BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                                    beans, ReactiveJwtDecoder.class, true, false)
                            .length
                    > 0;
        }

        private static Mono<String> extract(String claimName) {
            return ReactiveSecurityContextHolder.getContext()
                    .mapNotNull(SecurityContext::getAuthentication)
                    .filter(auth -> auth.isAuthenticated() && auth.getPrincipal() instanceof Jwt)
                    .map(auth -> {
                        String claim = extractClaim(auth, claimName);
                        return claim != null ? claim : "";
                    });
        }
    }
}

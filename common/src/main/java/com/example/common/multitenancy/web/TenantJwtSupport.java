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
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.ClassUtils;
import reactor.core.publisher.Mono;

/**
 * Optional Spring Security / JWT claim extraction helpers. Guarded by classpath checks so services
 * without {@code spring-security-oauth2-jose} never load security classes.
 */
final class TenantJwtSupport {

    private static final ClassLoader LOADER = TenantJwtSupport.class.getClassLoader();

    private static final boolean SERVLET_JWT_PRESENT =
            ClassUtils.isPresent("org.springframework.security.oauth2.jwt.Jwt", LOADER)
                    && ClassUtils.isPresent(
                            "org.springframework.security.core.context.SecurityContextHolder",
                            LOADER);

    private static final boolean OIDC_PRESENT =
            ClassUtils.isPresent(
                            "org.springframework.security.oauth2.core.oidc.user.OidcUser", LOADER)
                    && ClassUtils.isPresent(
                            "org.springframework.security.core.context.SecurityContextHolder",
                            LOADER);

    private static final boolean SERVLET_DECODER_PRESENT =
            SERVLET_JWT_PRESENT
                    && ClassUtils.isPresent(
                            "org.springframework.security.oauth2.jwt.JwtDecoder", LOADER);

    private static final boolean REACTIVE_JWT_PRESENT =
            SERVLET_JWT_PRESENT
                    && ClassUtils.isPresent(
                            "org.springframework.security.core.context.ReactiveSecurityContextHolder",
                            LOADER)
                    && ClassUtils.isPresent(
                            "org.springframework.security.oauth2.jwt.ReactiveJwtDecoder", LOADER);

    private TenantJwtSupport() {}

    static boolean isServletJwtEnabled(ListableBeanFactory beans) {
        return SERVLET_DECODER_PRESENT && ServletDecoderDelegate.hasDecoder(beans);
    }

    static JwtResolution resolveServletSecurityContext(String claimName) {
        if (!SERVLET_JWT_PRESENT && !OIDC_PRESENT) {
            return JwtResolution.UNAUTHENTICATED;
        }
        return ServletDelegate.resolve(claimName);
    }

    static @Nullable String extractFromServletSecurityContext(String claimName) {
        return resolveServletSecurityContext(claimName).tenantId();
    }

    static boolean isReactiveJwtEnabled(ListableBeanFactory beans) {
        return REACTIVE_JWT_PRESENT && ReactiveDelegate.hasDecoder(beans);
    }

    // An empty string represents an authenticated JWT with no tenant claim.
    static Mono<String> extractFromReactiveSecurityContext(String claimName) {
        if (!REACTIVE_JWT_PRESENT) {
            return Mono.empty();
        }
        return ReactiveDelegate.extract(claimName);
    }

    private static @Nullable String extractJwtClaim(Jwt jwt, String claimName) {
        Object claim = jwt.getClaim(claimName);
        return claim != null ? claim.toString() : null;
    }

    record JwtResolution(@Nullable String tenantId, boolean authenticatedToken) {
        static final JwtResolution UNAUTHENTICATED = new JwtResolution(null, false);
    }

    private static final class ServletDecoderDelegate {
        private static boolean hasDecoder(ListableBeanFactory beans) {
            return BeanFactoryUtils.beanNamesForTypeIncludingAncestors(
                                    beans, JwtDecoder.class, true, false)
                            .length
                    > 0;
        }
    }

    private static final class ServletDelegate {
        private static JwtResolution resolve(String claimName) {
            SecurityContext context = SecurityContextHolder.getContext();
            Authentication auth = context != null ? context.getAuthentication() : null;
            if (auth == null || !auth.isAuthenticated()) {
                return JwtResolution.UNAUTHENTICATED;
            }
            Object principal = auth.getPrincipal();
            if (SERVLET_JWT_PRESENT && principal instanceof Jwt jwt) {
                return new JwtResolution(extractJwtClaim(jwt, claimName), true);
            }
            if (OIDC_PRESENT && OidcDelegate.isOidcUser(principal)) {
                return new JwtResolution(OidcDelegate.extract(principal, claimName), true);
            }
            return JwtResolution.UNAUTHENTICATED;
        }
    }

    private static final class OidcDelegate {
        private static boolean isOidcUser(@Nullable Object principal) {
            return principal instanceof OidcUser;
        }

        private static @Nullable String extract(Object principal, String claimName) {
            OidcUser oidcUser = (OidcUser) principal;
            Object claim =
                    oidcUser.getIdToken() != null
                            ? oidcUser.getIdToken().getClaim(claimName)
                            : null;
            if (claim == null && oidcUser.getUserInfo() != null) {
                claim = oidcUser.getUserInfo().getClaim(claimName);
            }
            if (claim == null) {
                claim = oidcUser.getClaim(claimName);
            }
            return claim != null ? claim.toString() : null;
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
                        String claim = extractJwtClaim((Jwt) auth.getPrincipal(), claimName);
                        return claim != null ? claim : "";
                    });
        }
    }
}

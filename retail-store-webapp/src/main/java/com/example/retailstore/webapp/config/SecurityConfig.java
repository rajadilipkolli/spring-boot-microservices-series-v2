package com.example.retailstore.webapp.config;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.firewall.HttpFirewall;
import org.springframework.security.web.firewall.StrictHttpFirewall;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    private final ClientRegistrationRepository clientRegistrationRepository;
    private final String cspImgSrc;

    /**
     * Creates security configuration using the client registrations for OIDC logout.
     *
     * @param clientRegistrationRepository registered OAuth2 clients
     */
    public SecurityConfig(ClientRegistrationRepository clientRegistrationRepository) {
        this(clientRegistrationRepository, "'self' data: https://example.com");
    }

    @Autowired
    public SecurityConfig(
            ClientRegistrationRepository clientRegistrationRepository,
            @Value("${retailstore.csp.img-src:'self' data: https://example.com}") String cspImgSrc) {
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.cspImgSrc = cspImgSrc;
    }

    /**
     * Configures public routes, authenticated access, OAuth2 login, logout, and response headers.
     * Prometheus and metrics endpoints require the OPERATOR role; other nonpublic routes require
     * authentication. Uses cookie-based CSRF protection across all endpoints.
     *
     * @param http the security configuration builder
     * @param userAuthoritiesMapper mapper for authorities supplied by the identity provider
     * @return the configured security filter chain
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, GrantedAuthoritiesMapper userAuthoritiesMapper) {
        http.authorizeHttpRequests(c -> c.requestMatchers(SecurityConstants.PUBLIC_URLS)
                        .permitAll()
                        .requestMatchers("/actuator/prometheus", "/actuator/metrics", "/actuator/metrics/**")
                        .hasRole("OPERATOR")
                        .anyRequest()
                        .authenticated())
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.csrfTokenRepository(
                        CookieCsrfTokenRepository.withHttpOnlyFalse())) // Store token in a cookie
                .oauth2Login(oauth2 -> oauth2.loginPage("/login")
                        .defaultSuccessUrl("/", true)
                        .userInfoEndpoint(userInfo -> userInfo.userAuthoritiesMapper(userAuthoritiesMapper)))
                .logout(logout -> logout.clearAuthentication(true)
                        .invalidateHttpSession(true)
                        .logoutSuccessHandler(oidcLogoutSuccessHandler()))
                // Alpine's standard build evaluates template expressions with AsyncFunction.
                // Keep unsafe-eval until the templates can use Alpine's CSP build.
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; script-src 'self' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src "
                                + cspImgSrc
                                + "; connect-src 'self'")));

        return http.build();
    }

    /**
     * Creates an OIDC logout handler that redirects to the application base URL with a trailing
     * slash.
     *
     * @return the configured logout success handler
     */
    private LogoutSuccessHandler oidcLogoutSuccessHandler() {
        OidcClientInitiatedLogoutSuccessHandler oidcLogoutSuccessHandler =
                new OidcClientInitiatedLogoutSuccessHandler(this.clientRegistrationRepository);
        oidcLogoutSuccessHandler.setPostLogoutRedirectUri("{baseUrl}/");
        return oidcLogoutSuccessHandler;
    }

    @Bean
    HttpFirewall allowQueryHttpFirewall() {
        StrictHttpFirewall firewall = new StrictHttpFirewall();
        firewall.setAllowedHttpMethods(Set.of(
                HttpMethod.GET.name(),
                HttpMethod.HEAD.name(),
                HttpMethod.POST.name(),
                HttpMethod.PUT.name(),
                HttpMethod.PATCH.name(),
                HttpMethod.DELETE.name(),
                HttpMethod.OPTIONS.name(),
                HttpMethod.QUERY.name()));
        return firewall;
    }

    @Bean
    GrantedAuthoritiesMapper userAuthoritiesMapper() {
        return authorities -> {
            Set<GrantedAuthority> mappedAuthorities = new HashSet<>();

            authorities.forEach(authority -> {
                if (authority instanceof OidcUserAuthority oidcAuth) {
                    Map<String, Object> realmAccess = oidcAuth.getIdToken().getClaimAsMap("realm_access");
                    if (realmAccess == null && oidcAuth.getUserInfo() != null) {
                        realmAccess = oidcAuth.getUserInfo().getClaimAsMap("realm_access");
                    }
                    if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> realmRoles) {
                        addNormalizedRoles(mappedAuthorities, realmRoles);
                    }

                    Map<String, Object> resourceAccess = oidcAuth.getIdToken().getClaimAsMap("resource_access");
                    if (resourceAccess == null && oidcAuth.getUserInfo() != null) {
                        resourceAccess = oidcAuth.getUserInfo().getClaimAsMap("resource_access");
                    }

                    if (resourceAccess != null) {
                        // For Keycloak, azp usually holds the client ID
                        String clientId = oidcAuth.getIdToken().getClaimAsString("azp");
                        if (clientId == null || clientId.isBlank()) {
                            clientId = "retailstore-webapp";
                        }

                        Object clientAccess = resourceAccess.get(clientId);
                        if (clientAccess instanceof Map<?, ?> client
                                && client.get("roles") instanceof Collection<?> roleCollection) {
                            addNormalizedRoles(mappedAuthorities, roleCollection);
                        }
                    }
                }
                mappedAuthorities.add(authority);
            });

            return mappedAuthorities;
        };
    }

    private static void addNormalizedRoles(Set<GrantedAuthority> target, Collection<?> roles) {
        for (Object role : roles) {
            if (role instanceof String roleName && !roleName.isBlank()) {
                String normalized = roleName.trim().toUpperCase(Locale.ROOT);
                target.add(
                        new SimpleGrantedAuthority(normalized.startsWith("ROLE_") ? normalized : "ROLE_" + normalized));
            }
        }
    }
}

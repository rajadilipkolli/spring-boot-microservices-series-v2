/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/

package com.example.common.multitenancy.web;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantException;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Servlet filter that resolves the tenant identifier (preferring a verified JWT claim over the
 * configured HTTP header), validates it, and binds {@link TenantContext} for the request scope.
 */
public class TenantServletFilter extends OncePerRequestFilter {

    private final TenantProperties properties;

    public TenantServletFilter(TenantProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null) {
            return false;
        }
        String appPath = path.substring(request.getContextPath().length());
        return appPath.equals("/actuator") || appPath.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String jwtTenant =
                TenantJwtSupport.extractFromServletSecurityContext(properties.getJwtClaimName());
        String candidate =
                jwtTenant != null ? jwtTenant : request.getHeader(properties.getHeaderName());

        String tenantId;
        try {
            tenantId = TenantValidator.resolveAndValidate(candidate, properties);
        } catch (TenantException ex) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter()
                    .write(
                            "{\"title\":\"Invalid Tenant\",\"status\":400,\"detail\":\""
                                    + ex.getMessage().replace("\"", "\\\"")
                                    + "\"}");
            return;
        }

        if (tenantId == null) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            TenantContext.callWithTenant(
                    tenantId,
                    () -> {
                        filterChain.doFilter(request, response);
                        return null;
                    });
        } catch (ServletException | IOException | RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ServletException(ex);
        }
    }
}

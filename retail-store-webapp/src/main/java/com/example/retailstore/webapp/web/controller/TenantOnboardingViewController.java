package com.example.retailstore.webapp.web.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class TenantOnboardingViewController {

    /**
     * Serves the tenant onboarding page. Access is restricted to users with ADMIN role.
     *
     * @return Thymeleaf view name "tenants"
     */
    @GetMapping("/admin/tenants")
    @PreAuthorize("hasRole('ADMIN')")
    public String tenantsPage() {
        return "tenants";
    }

    /**
     * Serves the reassign user tenant page. Access is restricted to users with ADMIN role.
     *
     * @return Thymeleaf view name "reassign-tenant"
     */
    @GetMapping("/admin/tenants/reassign")
    @PreAuthorize("hasRole('ADMIN')")
    public String reassignTenantPage() {
        return "reassign-tenant";
    }
}

package com.example.retailstore.webapp.web.controller;

import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.response.TenantOnboardingResponse;
import com.example.retailstore.webapp.services.UserRegistrationService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class TenantOnboardingRestController {

    private static final Logger log = LoggerFactory.getLogger(TenantOnboardingRestController.class);

    private final UserRegistrationService userRegistrationService;

    public TenantOnboardingRestController(UserRegistrationService userRegistrationService) {
        this.userRegistrationService = userRegistrationService;
    }

    @PostMapping(
            value = "/api/admin/tenants",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TenantOnboardingResponse> onboardTenant(@Valid @RequestBody TenantOnboardingRequest request) {
        log.info("Admin onboarding tenant '{}' with initial user '{}'", request.tenantId(), request.username());
        CustomerResponse customer = userRegistrationService.onboardTenant(request);
        TenantOnboardingResponse response = new TenantOnboardingResponse(
                request.tenantId(), request.username(), customer.customerId(), "Tenant onboarded successfully");
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}

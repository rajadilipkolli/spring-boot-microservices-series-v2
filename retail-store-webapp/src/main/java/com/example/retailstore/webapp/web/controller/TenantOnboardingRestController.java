package com.example.retailstore.webapp.web.controller;

import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.model.request.BulkTenantReassignmentRequest;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.request.TenantReassignmentRequest;
import com.example.retailstore.webapp.model.response.TenantOnboardingResponse;
import com.example.retailstore.webapp.model.response.UserSummary;
import com.example.retailstore.webapp.services.UserRegistrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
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

    @PutMapping(
            value = "/api/admin/tenants/users/{username}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> reassignUserTenant(
            @PathVariable @NotBlank String username, @Valid @RequestBody TenantReassignmentRequest request) {
        log.info("Admin reassigning user '{}' to tenant '{}'", username, request.tenantId());
        userRegistrationService.reassignUserTenant(username, request.tenantId());
        return ResponseEntity.ok(Map.of(
                "username",
                username,
                "tenantId",
                request.tenantId(),
                "message",
                "User tenant updated successfully. User must re-login for the new tenant to take effect."));
    }

    @GetMapping(value = "/api/admin/tenants/users", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserSummary>> searchUsers(@RequestParam(defaultValue = "") String query) {
        return ResponseEntity.ok(userRegistrationService.searchUsers(query.trim()));
    }

    @PutMapping(
            value = "/api/admin/tenants/users",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> reassignUsersTenant(
            @Valid @RequestBody BulkTenantReassignmentRequest request) {
        log.info("Admin reassigning {} user(s) to tenant '{}'", request.usernames().size(), request.tenantId());
        userRegistrationService.reassignUsersTenant(request.usernames(), request.tenantId());
        return ResponseEntity.ok(Map.of(
                "usernames",
                request.usernames(),
                "tenantId",
                request.tenantId(),
                "updatedCount",
                request.usernames().size(),
                "message",
                "Updated "
                        + request.usernames().size()
                        + " user(s) to tenant '"
                        + request.tenantId()
                        + "'. Users must re-login for the new tenant to take effect."));
    }
}

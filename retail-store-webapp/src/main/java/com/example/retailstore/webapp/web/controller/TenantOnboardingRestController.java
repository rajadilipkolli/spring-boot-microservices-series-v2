package com.example.retailstore.webapp.web.controller;

import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.model.request.BulkTenantReassignmentRequest;
import com.example.retailstore.webapp.model.request.TenantOnboardingRequest;
import com.example.retailstore.webapp.model.request.TenantReassignmentRequest;
import com.example.retailstore.webapp.model.response.TenantOnboardingResponse;
import com.example.retailstore.webapp.model.response.UserSummary;
import com.example.retailstore.webapp.services.UserRegistrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class TenantOnboardingRestController {

    public record UserTenantReassignmentResponse(String username, String tenantId, String message) {}

    public record TenantAvailabilityResponse(String tenantId, boolean available, String message) {}

    public record BulkTenantReassignmentResponse(
            List<String> usernames,
            String tenantId,
            int updatedCount,
            Map<String, String> failed,
            int failedCount,
            String message) {}

    private static final Logger log = LoggerFactory.getLogger(TenantOnboardingRestController.class);

    private final UserRegistrationService userRegistrationService;

    public TenantOnboardingRestController(UserRegistrationService userRegistrationService) {
        this.userRegistrationService = userRegistrationService;
    }

    @GetMapping(value = "/api/admin/tenants/availability", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TenantAvailabilityResponse> checkTenantAvailability(@RequestParam @NotBlank String tenantId) {
        String normalized = tenantId.trim();
        boolean available = !userRegistrationService.isTenantRegistered(normalized);
        String message = available
                ? "Tenant ID '" + normalized + "' is available."
                : "Tenant ID '" + normalized + "' is already registered.";
        return ResponseEntity.ok(new TenantAvailabilityResponse(normalized, available, message));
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
    public ResponseEntity<UserTenantReassignmentResponse> reassignUserTenant(
            @PathVariable @NotBlank String username, @Valid @RequestBody TenantReassignmentRequest request) {
        log.info("Admin reassigning user '{}' to tenant '{}'", username, request.tenantId());
        userRegistrationService.reassignUserTenant(username, request.tenantId());
        return ResponseEntity.ok(
                new UserTenantReassignmentResponse(
                        username,
                        request.tenantId(),
                        "User tenant updated in Keycloak. Existing customer records, balances, and orders remain under the previous tenant and are not transferred. User must re-login for the new tenant to take effect."));
    }

    // Reverted from HTTP QUERY back to GET because Envoy Gateway in Kubernetes rejects the
    // non-standard QUERY verb with 400 Bad Request.
    @RequestMapping(
            value = "/api/admin/tenants/users",
            method = RequestMethod.GET,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserSummary>> searchUsers(
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return ResponseEntity.ok(userRegistrationService.searchUsers(query.trim(), page, size));
    }

    @PutMapping(
            value = "/api/admin/tenants/users",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<BulkTenantReassignmentResponse> reassignUsersTenant(
            @Valid @RequestBody BulkTenantReassignmentRequest request) {
        log.info(
                "Admin reassigning {} user(s) to tenant '{}'",
                request.usernames().size(),
                request.tenantId());
        UserRegistrationService.BulkReassignmentResult result =
                userRegistrationService.reassignUsersTenant(request.usernames(), request.tenantId());
        int updatedCount = result.updated().size();
        int failedCount = result.failed().size();
        String message = failedCount == 0
                ? "Updated "
                        + updatedCount
                        + " user(s) to tenant '"
                        + request.tenantId()
                        + "' in Keycloak. Existing customer records, balances, and orders remain under their previous tenant and are not transferred. Users must re-login for the new tenant to take effect."
                : "Updated "
                        + updatedCount
                        + " user(s) and failed "
                        + failedCount
                        + " user(s) for tenant '"
                        + request.tenantId()
                        + "'. Existing customer records, balances, and orders remain under their previous tenant and are not transferred.";
        HttpStatus status = failedCount == 0 ? HttpStatus.OK : HttpStatus.MULTI_STATUS;
        return ResponseEntity.status(status)
                .body(new BulkTenantReassignmentResponse(
                        result.updated(), request.tenantId(), updatedCount, result.failed(), failedCount, message));
    }
}

package com.example.retailstore.webapp.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.retailstore.webapp.services.UserRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class TenantAvailabilityControllerTest {

    @Test
    void checkTenantAvailability_returnsUnavailableWhenRegistered() {
        UserRegistrationService service = mock(UserRegistrationService.class);
        when(service.isTenantRegistered("acme")).thenReturn(true);
        TenantOnboardingRestController controller = new TenantOnboardingRestController(service);

        ResponseEntity<TenantOnboardingRestController.TenantAvailabilityResponse> response =
                controller.checkTenantAvailability(" acme ");

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().tenantId()).isEqualTo("acme");
        assertThat(response.getBody().available()).isFalse();
        assertThat(response.getBody().message()).contains("already registered");
    }

    @Test
    void checkTenantAvailability_returnsAvailableWhenUnused() {
        UserRegistrationService service = mock(UserRegistrationService.class);
        when(service.isTenantRegistered("new-co")).thenReturn(false);
        TenantOnboardingRestController controller = new TenantOnboardingRestController(service);

        ResponseEntity<TenantOnboardingRestController.TenantAvailabilityResponse> response =
                controller.checkTenantAvailability("new-co");

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().tenantId()).isEqualTo("new-co");
        assertThat(response.getBody().available()).isTrue();
        assertThat(response.getBody().message()).contains("available");
    }
}

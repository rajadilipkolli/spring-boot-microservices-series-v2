/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.web.controllers;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.paymentservice.config.DltSecurityConfig;
import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.services.DltRecordService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DltAdminController.class)
@Import(DltSecurityConfig.class)
@ActiveProfiles("test")
class DltAdminControllerTest {
    private static final String BASE = "/api/admin/dlt/records";
    @Autowired private MockMvc mvc;
    @MockitoBean private JwtDecoder decoder;
    @MockitoBean private DltRecordService service;

    @Test
    void deniesNonAdminsBeforeServiceAccess() throws Exception {
        when(decoder.decode("user")).thenReturn(token("USER"));
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        for (var request :
                List.of(
                        get(BASE),
                        get(BASE + "/1"),
                        post(BASE + "/1/replay"),
                        post(BASE + "/1/quarantine"))) {
            mvc.perform(request.header("Authorization", "Bearer user"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void allowsClientAdmin() throws Exception {
        when(decoder.decode("admin")).thenReturn(token("ADMIN"));
        mvc.perform(get(BASE).header("Authorization", "Bearer admin")).andExpect(status().isOk());
        verify(service).findRecords(null);
    }

    @Test
    void returnsStoredTenantOnAllRecordEndpoints() throws Exception {
        when(decoder.decode("admin")).thenReturn(token("ADMIN"));
        DltRecord record = new DltRecord();
        record.setTenantId("stored-tenant");
        when(service.findRecords(null)).thenReturn(List.of(record));
        when(service.findById(1L)).thenReturn(Optional.of(record));
        when(service.replay(1L)).thenReturn(Optional.of(record));
        when(service.quarantine(1L)).thenReturn(Optional.of(record));

        mvc.perform(get(BASE).header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tenantId").value("stored-tenant"));
        for (var request :
                List.of(get(BASE + "/1"), post(BASE + "/1/replay"), post(BASE + "/1/quarantine"))) {
            mvc.perform(request.header("Authorization", "Bearer admin"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tenantId").value("stored-tenant"));
        }

        record.setTenantId(null);
        mvc.perform(get(BASE + "/1").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(nullValue()));
    }

    private Jwt token(String role) {
        return Jwt.withTokenValue("test")
                .header("alg", "RS256")
                .subject("operator")
                .claim("tenant_id", "shop-a")
                .claim(
                        "resource_access",
                        Map.of("retailstore-webapp", Map.of("roles", List.of(role))))
                .build();
    }
}

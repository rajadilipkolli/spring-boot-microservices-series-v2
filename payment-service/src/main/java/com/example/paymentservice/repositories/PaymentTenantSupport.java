/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.repositories;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;

final class PaymentTenantSupport {

    private PaymentTenantSupport() {}

    static String currentTenant(TenantProperties properties) {
        String resolved =
                TenantValidator.resolveAndValidate(
                        TenantContext.getTenantId().orElse(null), properties);
        return resolved != null ? resolved : "default";
    }
}

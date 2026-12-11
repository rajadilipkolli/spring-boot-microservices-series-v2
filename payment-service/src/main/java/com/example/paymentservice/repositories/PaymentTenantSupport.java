/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.repositories;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;

final class PaymentTenantSupport {
    private PaymentTenantSupport() {}

    static String currentTenant(TenantProperties props) {
        return TenantContext.getTenantId().orElse(props.getDefaultTenant());
    }
}

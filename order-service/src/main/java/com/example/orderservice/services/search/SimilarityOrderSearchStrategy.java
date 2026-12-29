/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services.search;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.common.multitenancy.TenantValidator;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.repositories.OrderSearchRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * {@link OrderSearchStrategy} that uses PostgreSQL trigram similarity scoring. Selected only when
 * the mode is exactly {@code "similarity"} (case-insensitive). Requires the {@code pg_trgm}
 * extension and resolves the active tenant via {@link TenantValidator}.
 */
@Component
public class SimilarityOrderSearchStrategy implements OrderSearchStrategy {

    private final OrderSearchRepository orderSearchRepository;
    private final TenantProperties tenantProperties;

    public SimilarityOrderSearchStrategy(
            OrderSearchRepository orderSearchRepository, TenantProperties tenantProperties) {
        this.orderSearchRepository = orderSearchRepository;
        this.tenantProperties = tenantProperties;
    }

    @Override
    public boolean supports(String mode) {
        return "similarity".equalsIgnoreCase(mode);
    }

    /** Uses a threshold of 0.3 when none is provided; repository failures propagate. */
    @Override
    public Page<Long> search(
            String term, Long customerId, OrderStatus status, Double threshold, Pageable pageable) {
        double actualThreshold = threshold != null ? threshold : 0.3;
        String resolved =
                TenantValidator.resolveAndValidate(
                        TenantContext.getTenantId().orElse(null), tenantProperties);
        String tenantId = resolved != null ? resolved : "default";
        return orderSearchRepository.searchOrdersBySimilarity(
                tenantId,
                term,
                actualThreshold,
                customerId,
                status != null ? status.name() : null,
                pageable);
    }
}

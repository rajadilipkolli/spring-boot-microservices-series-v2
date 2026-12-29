/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services.search;

import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.repositories.OrderSearchRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * {@link OrderSearchStrategy} that uses ILIKE-based keyword matching. Selected for any mode other
 * than {@code "similarity"}; the {@code threshold} parameter is ignored.
 */
@Component
public class KeywordOrderSearchStrategy implements OrderSearchStrategy {

    private final OrderSearchRepository orderSearchRepository;

    public KeywordOrderSearchStrategy(OrderSearchRepository orderSearchRepository) {
        this.orderSearchRepository = orderSearchRepository;
    }

    /** Returns {@code true} for every mode except {@code "similarity"} (case-insensitive). */
    @Override
    public boolean supports(String mode) {
        return !"similarity".equalsIgnoreCase(mode);
    }

    /**
     * Searches orders using case-insensitive keyword matching. The {@code threshold} parameter is
     * not used. Repository failures propagate.
     */
    @Override
    public Page<Long> search(
            String term, Long customerId, OrderStatus status, Double threshold, Pageable pageable) {
        return orderSearchRepository.searchOrdersByKeyword(term, customerId, status, pageable);
    }
}

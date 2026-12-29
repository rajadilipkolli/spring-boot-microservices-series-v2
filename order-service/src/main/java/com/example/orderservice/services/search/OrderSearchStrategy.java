/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services.search;

import com.example.orderservice.entities.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Strategy contract for order full-text search. Implementations select a search algorithm based on
 * the requested mode and return matching order IDs as a page.
 */
public interface OrderSearchStrategy {

    /**
     * Returns whether this strategy handles the given search mode.
     *
     * @param mode case-insensitive mode string sent by the caller (e.g. {@code "similarity"})
     * @return {@code true} if this strategy should be used for the mode
     */
    boolean supports(String mode);

    /**
     * Searches orders matching the term using this strategy's algorithm and returns a page of
     * matching order IDs. Pagination and sorting are governed by {@code pageable}.
     *
     * @param term text to search for
     * @param customerId customer to filter by, or {@code null} for all customers
     * @param status status to filter by, or {@code null} for all statuses
     * @param threshold similarity cutoff (strategy-specific semantics; may be ignored)
     * @param pageable pagination and sorting options
     * @return matching order IDs and pagination metadata
     */
    Page<Long> search(
            String term, Long customerId, OrderStatus status, Double threshold, Pageable pageable);
}

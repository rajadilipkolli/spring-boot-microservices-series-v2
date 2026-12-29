package com.example.retailstore.webapp.clients.catalog;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Response payload for cursor-paginated catalog browsing.
 */
public record ProductCursorResponse(
        List<ProductResponse> data,
        boolean hasNext,
        @Nullable String nextCursor) {}

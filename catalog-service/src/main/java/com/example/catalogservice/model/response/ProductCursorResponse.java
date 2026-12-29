/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.model.response;

import java.io.Serializable;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Response payload for keyset/cursor-based catalog browsing. Traversal sees live data and avoids
 * OFFSET and COUNT queries.
 */
public record ProductCursorResponse(
        List<ProductResponse> data, boolean hasNext, @Nullable String nextCursor)
        implements Serializable {

    private static final long serialVersionUID = 1L;
}

/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.config;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe tracker for SQL statements executed through an R2DBC {@code ProxyConnectionFactory}.
 */
public class QueryCounter {

    private final ConcurrentLinkedQueue<String> queries = new ConcurrentLinkedQueue<>();
    private final AtomicInteger selectCount = new AtomicInteger();
    private final AtomicInteger insertCount = new AtomicInteger();
    private final AtomicInteger updateCount = new AtomicInteger();
    private final AtomicInteger deleteCount = new AtomicInteger();

    public void record(String query) {
        if (query == null || query.isBlank()) {
            return;
        }
        String trimmed = query.stripLeading();
        queries.add(trimmed);
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (upper.startsWith("SELECT")) {
            selectCount.incrementAndGet();
        } else if (upper.startsWith("INSERT")) {
            insertCount.incrementAndGet();
        } else if (upper.startsWith("UPDATE")) {
            updateCount.incrementAndGet();
        } else if (upper.startsWith("DELETE")) {
            deleteCount.incrementAndGet();
        }
    }

    public void reset() {
        queries.clear();
        selectCount.set(0);
        insertCount.set(0);
        updateCount.set(0);
        deleteCount.set(0);
    }

    public List<String> getQueries() {
        return List.copyOf(queries);
    }

    public int queryCount() {
        return queries.size();
    }

    public int selectCount() {
        return selectCount.get();
    }

    public int insertCount() {
        return insertCount.get();
    }

    public int updateCount() {
        return updateCount.get();
    }

    public int deleteCount() {
        return deleteCount.get();
    }
}

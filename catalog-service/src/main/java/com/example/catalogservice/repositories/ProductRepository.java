/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.repositories;

import com.example.catalogservice.entities.Product;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ProductRepository extends ReactiveCrudRepository<Product, Long> {

    /**
     * Counts distinct active product codes matching the supplied codes case-insensitively. Database
     * errors propagate through the returned Mono.
     */
    @Query(
            """
            SELECT COUNT(DISTINCT UPPER(product_code)) FROM products
            WHERE UPPER(product_code) IN (:productCodeList)
              AND deleted = false
            """)
    Mono<Long> countDistinctByProductCodeAllIgnoreCaseInAndDeletedFalse(
            List<String> productCodeList);

    /** Counts active products with the given case-insensitive code; database errors propagate. */
    Mono<Long> countByProductCodeAllIgnoreCaseAndDeletedFalse(String productCode);

    /**
     * Finds an active product by ID, emitting nothing if absent or deleted. Database errors
     * propagate through the returned Mono.
     */
    Mono<Product> findByIdAndDeletedFalse(Long id);

    /**
     * Finds an active product by case-insensitive code, emitting nothing if no active match exists.
     * Database errors propagate through the returned Mono.
     */
    Mono<Product> findByProductCodeAllIgnoreCaseAndDeletedFalse(String productCode);

    /**
     * Finds a deleted product by case-insensitive code for restoration, emitting nothing if no
     * deleted match exists. Database errors propagate through the returned Mono.
     */
    Mono<Product> findByProductCodeAllIgnoreCaseAndDeletedTrue(String productCode);

    Mono<Void> deleteByProductCodeAllIgnoreCase(String productCode);

    /**
     * Fetches the first {@code limit} active products ordered by ascending ID for cursor paging.
     */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
            ORDER BY id ASC
            LIMIT :limit
            """)
    Flux<Product> findFirstActiveCursorPage(int limit);

    /** Fetches up to {@code limit} active products strictly after {@code lastId}, ordered by ID. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND id > :lastId
            ORDER BY id ASC
            LIMIT :limit
            """)
    Flux<Product> findActiveCursorPageAfter(long lastId, int limit);

    /**
     * Fetches the first {@code limit} active products matching term via ILIKE ordered by ID.
     *
     * <p>{@code ORDER BY id + 0 ASC} is an intentional PostgreSQL planner hint so the planner uses
     * the {@code pg_trgm} GIN indexes instead of walking {@code pk_products}.
     */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND (product_name ILIKE CONCAT('%', :term, '%')
                   OR description ILIKE CONCAT('%', :term, '%'))
            ORDER BY id + 0 ASC
            LIMIT :limit
            """)
    Flux<Product> findFirstByTermCursor(String term, int limit);

    /** Fetches active products matching term via ILIKE strictly after {@code lastId}. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND id > :lastId
              AND (product_name ILIKE CONCAT('%', :term, '%')
                   OR description ILIKE CONCAT('%', :term, '%'))
            ORDER BY id + 0 ASC
            LIMIT :limit
            """)
    Flux<Product> findByTermCursorAfter(String term, long lastId, int limit);

    /** Fetches the first {@code limit} active products within the inclusive price range. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND price BETWEEN :minPrice AND :maxPrice
            ORDER BY id ASC
            LIMIT :limit
            """)
    Flux<Product> findFirstByPriceRangeCursor(BigDecimal minPrice, BigDecimal maxPrice, int limit);

    /** Fetches active products within the inclusive price range strictly after {@code lastId}. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND id > :lastId
              AND price BETWEEN :minPrice AND :maxPrice
            ORDER BY id ASC
            LIMIT :limit
            """)
    Flux<Product> findByPriceRangeCursorAfter(
            BigDecimal minPrice, BigDecimal maxPrice, long lastId, int limit);

    /** Fetches the first {@code limit} active products matching term and price range. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND price BETWEEN :minPrice AND :maxPrice
              AND (product_name ILIKE CONCAT('%', :term, '%')
                   OR description ILIKE CONCAT('%', :term, '%'))
            ORDER BY id + 0 ASC
            LIMIT :limit
            """)
    Flux<Product> findFirstByTermAndPriceRangeCursor(
            String term, BigDecimal minPrice, BigDecimal maxPrice, int limit);

    /** Fetches active products matching term and price range strictly after {@code lastId}. */
    @Query(
            """
            SELECT * FROM products
            WHERE deleted = false
              AND id > :lastId
              AND price BETWEEN :minPrice AND :maxPrice
              AND (product_name ILIKE CONCAT('%', :term, '%')
                   OR description ILIKE CONCAT('%', :term, '%'))
            ORDER BY id + 0 ASC
            LIMIT :limit
            """)
    Flux<Product> findByTermAndPriceRangeCursorAfter(
            String term, BigDecimal minPrice, BigDecimal maxPrice, long lastId, int limit);
}

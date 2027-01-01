/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.services;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.exception.CustomResponseStatusException;
import com.example.catalogservice.exception.ProductAlreadyExistsException;
import com.example.catalogservice.exception.ProductNotFoundException;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.catalogservice.utils.AppConstants;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.hypersistence.tsid.TSID;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import io.micrometer.observation.annotation.Observed;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.NoTransactionException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.TransactionSynchronization;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

/**
 * Core product lifecycle service for the catalog. Handles CRUD operations, cursor-based listing and
 * search, inventory availability enrichment, and outbox event publication. Responses are served
 * from a two-level cache: an in-process Caffeine cache for the first page and a Redis cache for all
 * pages and individual lookups. Cache keys are versioned using a generation counter so that
 * mutations can invalidate all stale entries without enumerating them.
 */
@Service
@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
@Loggable
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private static final Duration CACHE_EXPIRY = Duration.ofMinutes(5);
    private static final String CACHE_KEY_VERSION = "v3";
    private static final String CACHE_GENERATION_KEY = "catalog:product:cache:generation";
    private static final String CACHE_MUTATIONS_KEY = CACHE_GENERATION_KEY + ":pending";

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final OutboxService outboxService;
    private final ReactiveRedisOperations<String, Object> redisOps;
    private final ReactiveStringRedisTemplate generationRedis;
    private final ProductAvailabilityEnricher productAvailabilityEnricher;

    private final @Nullable TransactionalOperator transactionalOperator;
    private final TSID.Factory tsidFactory;
    private final @Nullable MeterRegistry meterRegistry;

    private final AsyncCache<String, ProductCursorResponse> hotPageCache =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofSeconds(20))
                    .maximumSize(200)
                    .recordStats()
                    .buildAsync();

    public ProductService(
            ProductRepository productRepository,
            ProductMapper productMapper,
            OutboxService outboxService,
            ReactiveRedisOperations<String, Object> redisOps,
            ReactiveStringRedisTemplate generationRedis,
            ProductAvailabilityEnricher productAvailabilityEnricher,
            @Nullable TransactionalOperator transactionalOperator,
            TSID.Factory tsidFactory,
            @Nullable MeterRegistry meterRegistry) {
        this.productRepository = productRepository;
        this.productMapper = productMapper;
        this.outboxService = outboxService;
        this.redisOps = redisOps;
        this.generationRedis = generationRedis;
        this.productAvailabilityEnricher = productAvailabilityEnricher;
        this.transactionalOperator = transactionalOperator;
        this.tsidFactory = tsidFactory;
        this.meterRegistry = meterRegistry;
        if (meterRegistry != null) {
            CaffeineCacheMetrics.monitor(
                    meterRegistry, hotPageCache.synchronous(), "catalog.hotPageCache");
        }
    }

    /**
     * Fetches a keyset/cursor page of active products ordered by ascending ID under tenant RLS,
     * caching the first page ({@code cursor == null}) in L1 Caffeine (20s) and Redis (5m).
     */
    @Observed(name = "product.findAll", contextualName = "find-all-products")
    public Mono<ProductCursorResponse> findAllProducts(int limit, @Nullable String cursor) {
        if (limit < 1 || limit > AppConstants.MAX_CURSOR_LIMIT) {
            return Mono.error(
                    new CustomResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "limit must be between 1 and " + AppConstants.MAX_CURSOR_LIMIT));
        }
        return Mono.deferContextual(ctx -> {
            String tenant = resolveTenant(ctx);
            Long lastId;
            try {
                lastId = decodeCursor(cursor, tenant);
            } catch (IllegalArgumentException ex) {
                return Mono.error(
                        new CustomResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage()));
            }
            Supplier<Mono<ProductCursorResponse>> source =
                    () ->
                            fetchCursorPage(
                                    tenant,
                                    limit,
                                    lastId == null
                                            ? productRepository.findFirstActiveCursorPage(limit + 1)
                                            : productRepository.findActiveCursorPageAfter(
                                                    lastId, limit + 1));

            if (lastId != null) {
                return cacheGeneration()
                        .flatMap(gen ->
                                cachedByKey(
                                        cursorCacheKey(tenant, limit, cursor) + ":" + gen, source))
                        .switchIfEmpty(Mono.defer(source));
            }
            return cacheGeneration()
                    .flatMap(gen -> {
                        String cacheKey = cursorCacheKey(tenant, limit, null) + ":" + gen;
                        return Mono.fromFuture(
                                hotPageCache
                                        .get(
                                                cacheKey,
                                                (k, executor) ->
                                                        cachedByKey(k, source)
                                                                .contextWrite(ctx)
                                                                .toFuture())
                                        .copy());
                    })
                    .switchIfEmpty(Mono.defer(source));
        });
    }

    /**
     * Looks up an active product by its numeric ID, enriches it with live inventory availability,
     * and returns the result. The response is served from the Redis cache when available.
     *
     * @param id product identifier
     * @return the product response, or an error signal wrapping {@link ProductNotFoundException}
     *     when no active product exists with this ID
     */
    @Observed(name = "product.findProductById", contextualName = "findProductById")
    public Mono<ProductResponse> findProductById(Long id) {
        return cached(
                tenant -> productIdCacheKey(tenant, id),
                () ->
                        productRepository
                                .findByIdAndDeletedFalse(id)
                                .switchIfEmpty(Mono.error(new ProductNotFoundException(id)))
                                .map(productMapper::toProductResponse)
                                .flatMap(this::fetchInventoryAndUpdateProductResponse));
    }

    /**
     * Looks up an active product by its product code, optionally enriching the response with live
     * inventory availability. The base response is served from the Redis cache when available.
     *
     * @param productCode product code to search for (case-insensitive)
     * @param fetchInStock when {@code true}, the response is enriched with inventory availability
     * @return the product response, or an error signal wrapping {@link ProductNotFoundException}
     *     when no active product exists with this code
     */
    @Observed(name = "product.findByCode", contextualName = "findByProductCode")
    public Mono<ProductResponse> findProductByProductCode(
            String productCode, boolean fetchInStock) {
        Mono<ProductResponse> productResponseMono =
                cached(
                        tenant -> productCodeCacheKey(tenant, productCode),
                        () ->
                                productRepository
                                        .findByProductCodeAllIgnoreCaseAndDeletedFalse(productCode)
                                        .map(productMapper::toProductResponse)
                                        .switchIfEmpty(
                                                Mono.error(
                                                        new ProductNotFoundException(
                                                                productCode))));

        if (fetchInStock) {
            return productResponseMono.flatMap(this::fetchInventoryAndUpdateProductResponse);
        }
        return productResponseMono;
    }

    private Mono<ProductResponse> fetchInventoryAndUpdateProductResponse(
            ProductResponse productResponse) {
        return productAvailabilityEnricher.enrichWithAvailability(productResponse);
    }

    /**
     * Creates or reactivates a product. If an active product with the same code already exists its
     * details are returned unchanged. If a soft-deleted product exists its fields are updated and
     * it is reactivated. Otherwise a new product is created. An outbox event is published and the
     * cache is evicted after a successful save.
     *
     * <p>Concurrent inserts and restores with the same code return the winning product.
     *
     * @param productRequest data for the product to create or reactivate
     * @return the saved or existing product response
     * @throws ProductAlreadyExistsException if a concurrent insert wins and the product then
     *     disappears before it can be re-fetched
     */
    @Transactional
    @Observed(name = "product.save", contextualName = "saving-product")
    public Mono<ProductResponse> saveProduct(ProductRequest productRequest) {
        return productRepository
                .findByProductCodeAllIgnoreCaseAndDeletedFalse(productRequest.productCode())
                .map(productMapper::toProductResponse)
                .switchIfEmpty(Mono.defer(() -> createAndSaveProductInTx(productRequest)))
                .onErrorResume(
                        error ->
                                error instanceof DuplicateKeyException
                                        || error instanceof OptimisticLockingFailureException,
                        e -> {
                            log.info(
                                    "Concurrent save detected for product code: {}",
                                    productRequest.productCode());
                            return productRepository
                                    .findByProductCodeAllIgnoreCaseAndDeletedFalse(
                                            productRequest.productCode())
                                    .map(productMapper::toProductResponse)
                                    .switchIfEmpty(
                                            Mono.error(
                                                    new ProductAlreadyExistsException(
                                                            productRequest.productCode())));
                        })
                .delayUntil(p -> evictProductCache(p.id(), p.productCode()));
    }

    private Mono<ProductResponse> createAndSaveProductInTx(ProductRequest productRequest) {
        Mono<ProductResponse> mono = createAndSaveProduct(productRequest);
        return transactionalOperator != null ? mono.as(transactionalOperator::transactional) : mono;
    }

    /** Creates or restores a product, returning a conflict if the code is already active. */
    @Transactional
    public Mono<ProductResponse> createProductStrict(ProductRequest productRequest) {
        String code = productRequest.productCode();
        return productRepository
                .findByProductCodeAllIgnoreCaseAndDeletedFalse(code)
                .flatMap(product ->
                        Mono.<ProductResponse>error(new ProductAlreadyExistsException(code)))
                .switchIfEmpty(Mono.defer(() -> createAndSaveProductInTx(productRequest)))
                .onErrorMap(
                        DuplicateKeyException.class, e -> new ProductAlreadyExistsException(code))
                .onErrorMap(
                        OptimisticLockingFailureException.class,
                        e -> new ProductAlreadyExistsException(code))
                .delayUntil(p -> evictProductCache(p.id(), p.productCode()));
    }

    /**
     * Reactivates a soft-deleted product or creates a new one, then publishes a {@code
     * PRODUCT_CREATED} outbox event. A savepoint lets the idempotent caller look up the winning row
     * after a failed write. Callers are responsible for cache eviction.
     *
     * @param productRequest data for the product to create or reactivate
     * @return the saved product response
     */
    @Transactional(propagation = Propagation.NESTED)
    public Mono<ProductResponse> createAndSaveProduct(ProductRequest productRequest) {
        return productRepository
                .findByProductCodeAllIgnoreCaseAndDeletedTrue(productRequest.productCode())
                .map(product -> {
                    String storedProductCode = product.getProductCode();
                    productMapper.mapProductWithRequest(productRequest, product);
                    product.setProductCode(storedProductCode);
                    return product.setDeleted(false);
                })
                .switchIfEmpty(
                        Mono.fromSupplier(() -> {
                            Product product = productMapper.toEntity(productRequest);
                            product.setId(tsidFactory.generate().toLong());
                            product.setNew(true);
                            return product;
                        }))
                .flatMap(productRepository::save)
                .flatMap(savedProduct ->
                        outboxService
                                .createOutboxEvent(
                                        "PRODUCT",
                                        savedProduct.getProductCode(),
                                        "PRODUCT_CREATED",
                                        productMapper.toProductDto(savedProduct))
                                .thenReturn(savedProduct))
                .map(productMapper::toProductResponse);
    }

    /**
     * Soft-deletes an active product by setting its {@code deleted} flag, publishes a {@code
     * PRODUCT_DELETED} outbox event, and evicts the product from the cache.
     *
     * @param id product identifier
     * @return an empty publisher that completes once the product is deleted and the cache is
     *     evicted, or an error signal wrapping {@link ProductNotFoundException} when no active
     *     product exists with this ID
     */
    @Transactional
    @Observed(name = "product.deleteById", contextualName = "deleteProductById")
    public Mono<Void> deleteProductById(Long id) {
        return productRepository
                .findByIdAndDeletedFalse(id)
                .switchIfEmpty(Mono.error(new ProductNotFoundException(id)))
                .flatMap(product -> {
                    product.setDeleted(true);
                    return productRepository
                            .save(product)
                            .flatMap(savedProduct ->
                                    outboxService
                                            .createOutboxEvent(
                                                    "PRODUCT",
                                                    savedProduct.getProductCode(),
                                                    "PRODUCT_DELETED",
                                                    productMapper.toProductDto(savedProduct))
                                            .then(
                                                    evictProductCache(
                                                            id, savedProduct.getProductCode())));
                });
    }

    /**
     * Checks whether all supplied product codes correspond to active (non-deleted) products.
     *
     * @param productCodes product codes to check (case-insensitive)
     * @return {@code true} when every supplied code maps to an active product; {@code false}
     *     otherwise
     */
    public Mono<Boolean> productExistsByProductCodes(List<String> productCodes) {
        log.info("checking if products Exists :{}", productCodes);
        List<String> normalizedCodes =
                productCodes.stream()
                        .map(code -> code.toUpperCase(Locale.ROOT))
                        .distinct()
                        .toList();
        if (normalizedCodes.isEmpty()) {
            return Mono.just(true);
        }
        return productRepository
                .countDistinctByProductCodeAllIgnoreCaseInAndDeletedFalse(normalizedCodes)
                .map(count -> count == normalizedCodes.size());
    }

    /**
     * Looks up an active product by its numeric ID and maps the result to a {@link
     * ProductResponse}. No inventory enrichment is performed.
     *
     * @param id product identifier
     * @return the product response, or an empty publisher when no active product exists
     */
    @Observed(name = "product.findById", contextualName = "findById")
    public Mono<ProductResponse> findByIdWithMapping(Long id) {
        return findById(id).map(productMapper::toProductResponse);
    }

    /**
     * Updates an active product identified by {@code id} with the supplied request data, publishes
     * a {@code PRODUCT_UPDATED} outbox event, and evicts the affected cache entries.
     *
     * @param id product identifier
     * @param productRequest updated product data
     * @return the updated product response, or an error signal wrapping {@link
     *     ProductNotFoundException} when no active product exists with this ID
     */
    @Transactional
    public Mono<ProductResponse> updateProduct(Long id, ProductRequest productRequest) {
        return productRepository
                .findByIdAndDeletedFalse(id)
                .switchIfEmpty(Mono.error(new ProductNotFoundException(id)))
                .flatMap(product -> updateProduct(productRequest, product));
    }

    /**
     * Applies {@code productRequest} to the supplied {@link Product} entity, saves it, publishes a
     * {@code PRODUCT_UPDATED} outbox event, and evicts old and new product code cache entries. Use
     * this overload when the caller has already loaded the entity.
     *
     * @param productRequest updated product data
     * @param product the entity to update in place
     * @return the updated product response
     */
    @Transactional
    public Mono<ProductResponse> updateProduct(ProductRequest productRequest, Product product) {
        String previousProductCode = product.getProductCode();
        productMapper.mapProductWithRequest(productRequest, product);

        return productRepository
                .save(product)
                .flatMap(savedProduct ->
                        outboxService
                                .createOutboxEvent(
                                        "PRODUCT",
                                        savedProduct.getProductCode(),
                                        "PRODUCT_UPDATED",
                                        productMapper.toProductDto(savedProduct))
                                .thenReturn(savedProduct))
                .map(productMapper::toProductResponse)
                .delayUntil(p -> evictProductCache(p.id(), previousProductCode, p.productCode()));
    }

    /**
     * Looks up an active product entity by its numeric ID without mapping or inventory enrichment.
     *
     * @param id product identifier
     * @return the raw entity, or an empty publisher when no active product exists
     */
    public Mono<Product> findById(Long id) {
        return this.productRepository.findByIdAndDeletedFalse(id);
    }

    /**
     * Searches active products whose name or description matches {@code term} using cursor-based
     * pagination.
     *
     * @param term search term applied against product name and description
     * @param limit maximum number of results per page; must be between 1 and {@value
     *     AppConstants#MAX_CURSOR_LIMIT}
     * @param cursor opaque continuation token from a previous response, or {@code null} for the
     *     first page
     * @return the page of matching products, an optional next-page cursor, and a {@code hasNext}
     *     flag; or an error signal when the limit or cursor is invalid
     */
    public Mono<ProductCursorResponse> searchProductsByTerm(
            String term, int limit, @Nullable String cursor) {
        return executeCursorSearch(
                limit,
                cursor,
                (lastId, fetchLimit) ->
                        lastId == null
                                ? productRepository.findFirstByTermCursor(term, fetchLimit)
                                : productRepository.findByTermCursorAfter(
                                        term, lastId, fetchLimit));
    }

    /**
     * Searches active products whose price falls within the inclusive range [{@code minPrice},
     * {@code maxPrice}] using cursor-based pagination.
     *
     * @param minPrice lower bound of the price range (inclusive)
     * @param maxPrice upper bound of the price range (inclusive)
     * @param limit maximum number of results per page; must be between 1 and {@value
     *     AppConstants#MAX_CURSOR_LIMIT}
     * @param cursor opaque continuation token from a previous response, or {@code null} for the
     *     first page
     * @return the page of matching products, an optional next-page cursor, and a {@code hasNext}
     *     flag; or an error signal when the limit or cursor is invalid
     */
    public Mono<ProductCursorResponse> searchProductsByPriceRange(
            BigDecimal minPrice, BigDecimal maxPrice, int limit, @Nullable String cursor) {
        return executeCursorSearch(
                limit,
                cursor,
                (lastId, fetchLimit) ->
                        lastId == null
                                ? productRepository.findFirstByPriceRangeCursor(
                                        minPrice, maxPrice, fetchLimit)
                                : productRepository.findByPriceRangeCursorAfter(
                                        minPrice, maxPrice, lastId, fetchLimit));
    }

    /**
     * Searches active products matching both the text term and the inclusive price range [{@code
     * minPrice}, {@code maxPrice}] using cursor-based pagination.
     *
     * @param term search term applied against product name and description
     * @param minPrice lower bound of the price range (inclusive)
     * @param maxPrice upper bound of the price range (inclusive)
     * @param limit maximum number of results per page; must be between 1 and {@value
     *     AppConstants#MAX_CURSOR_LIMIT}
     * @param cursor opaque continuation token from a previous response, or {@code null} for the
     *     first page
     * @return the page of matching products, an optional next-page cursor, and a {@code hasNext}
     *     flag; or an error signal when the limit or cursor is invalid
     */
    public Mono<ProductCursorResponse> searchProductsByTermAndPriceRange(
            String term,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            int limit,
            @Nullable String cursor) {
        return executeCursorSearch(
                limit,
                cursor,
                (lastId, fetchLimit) ->
                        lastId == null
                                ? productRepository.findFirstByTermAndPriceRangeCursor(
                                        term, minPrice, maxPrice, fetchLimit)
                                : productRepository.findByTermAndPriceRangeCursorAfter(
                                        term, minPrice, maxPrice, lastId, fetchLimit));
    }

    private Mono<ProductCursorResponse> executeCursorSearch(
            int limit, @Nullable String cursor, CursorQuerySupplier querySupplier) {
        if (limit < 1 || limit > AppConstants.MAX_CURSOR_LIMIT) {
            return Mono.error(
                    new CustomResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "limit must be between 1 and " + AppConstants.MAX_CURSOR_LIMIT));
        }
        return Mono.deferContextual(ctx -> {
            String tenant = resolveTenant(ctx);
            Long lastId;
            try {
                lastId = decodeCursor(cursor, tenant);
            } catch (IllegalArgumentException ex) {
                return Mono.error(
                        new CustomResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage()));
            }
            return fetchCursorPage(tenant, limit, querySupplier.fetch(lastId, limit + 1));
        });
    }

    private Mono<ProductCursorResponse> fetchCursorPage(
            String tenant, int limit, Flux<Product> query) {
        return query.collectList()
                .flatMap(rows -> {
                    boolean hasNext = rows.size() > limit;
                    List<Product> pageRows = hasNext ? rows.subList(0, limit) : rows;
                    if (pageRows.isEmpty()) {
                        return Mono.just(
                                new ProductCursorResponse(Collections.emptyList(), false, null));
                    }
                    String nextCursor =
                            hasNext ? encodeCursor(tenant, pageRows.getLast().getId()) : null;
                    List<ProductResponse> responses =
                            pageRows.stream().map(productMapper::toProductResponse).toList();
                    return productAvailabilityEnricher
                            .enrichWithAvailability(responses)
                            .map(enriched ->
                                    new ProductCursorResponse(enriched, hasNext, nextCursor));
                });
    }

    @FunctionalInterface
    private interface CursorQuerySupplier {
        Flux<Product> fetch(@Nullable Long lastId, int fetchLimit);
    }

    private String encodeCursor(String tenant, long lastId) {
        String raw = "v1:" + tenant + ":" + lastId;
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private @Nullable Long decodeCursor(@Nullable String cursor, String expectedTenant) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        String decoded;
        try {
            decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Malformed cursor token");
        }
        String[] parts = decoded.split(":", 3);
        if (parts.length != 3 || !"v1".equals(parts[0])) {
            throw new IllegalArgumentException("Unsupported or malformed cursor version");
        }
        if (!expectedTenant.equals(parts[1])) {
            throw new IllegalArgumentException("Cursor tenant does not match request tenant");
        }
        try {
            long id = Long.parseLong(parts[2]);
            if (id <= 0) {
                throw new IllegalArgumentException("Cursor product ID must be positive");
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Malformed cursor product ID");
        }
    }

    private String resolveTenant(ContextView contextView) {
        return TenantContext.getFromReactorContext(contextView).orElse("default");
    }

    private String cursorCacheKey(String tenant, int limit, @Nullable String cursor) {
        return CACHE_KEY_VERSION
                + ":"
                + tenant
                + ":products:cursor:"
                + limit
                + ":"
                + (cursor == null || cursor.isBlank() ? "first" : cursor);
    }

    private String productIdCacheKey(String tenant, Long id) {
        return CACHE_KEY_VERSION + ":" + tenant + ":product:" + id;
    }

    private String productCodeCacheKey(String tenant, String productCode) {
        return CACHE_KEY_VERSION
                + ":"
                + tenant
                + ":productCode:"
                + productCode.toLowerCase(Locale.ROOT);
    }

    private Mono<String> readGeneration() {
        // Seed a missing counter from the epoch so a Redis flush cannot reuse low generations
        // that may still be live in the in-process hotPageCache (20s TTL).
        return Mono.defer(() -> generationRedis.opsForValue().get(CACHE_GENERATION_KEY))
                .switchIfEmpty(
                        Mono.defer(() -> {
                            String seed = String.valueOf(Instant.now().toEpochMilli());
                            return generationRedis
                                    .opsForValue()
                                    .setIfAbsent(CACHE_GENERATION_KEY, seed)
                                    .flatMap(set ->
                                            Boolean.TRUE.equals(set)
                                                    ? Mono.just(seed)
                                                    : generationRedis
                                                            .opsForValue()
                                                            .get(CACHE_GENERATION_KEY)
                                                            .defaultIfEmpty(seed));
                        }));
    }

    private Mono<String> cacheGeneration() {
        // Read the generation first: a new generation is safe only once its writers finish.
        return readGeneration()
                .filterWhen(ignored ->
                        generationRedis
                                .opsForSet()
                                .size(CACHE_MUTATIONS_KEY)
                                .map(size -> size == 0))
                .onErrorResume(ex -> {
                    recordCacheMetric("generation", "error");
                    log.warn("Product cache generation unavailable; bypassing cache", ex);
                    return Mono.empty();
                });
    }

    private <T> Mono<T> cached(Function<String, String> keyBuilder, Supplier<Mono<T>> source) {
        return Mono.deferContextual(ctx -> {
            String tenant = resolveTenant(ctx);
            String key = keyBuilder.apply(tenant);
            return cacheGeneration()
                    .map(generation -> cachedByKey(key + ":" + generation, source))
                    .switchIfEmpty(Mono.fromSupplier(source))
                    .flatMap(Function.identity());
        });
    }

    private <T> Mono<T> cachedByKey(String cacheKey, Supplier<Mono<T>> source) {
        return this.<T>readCache(cacheKey)
                .switchIfEmpty(
                        Mono.defer(source)
                                .flatMap(
                                        result -> writeCache(cacheKey, result).thenReturn(result)));
    }

    @SuppressWarnings("unchecked")
    private <T> Mono<T> readCache(String cacheKey) {
        return Mono.defer(() -> redisOps.opsForValue().get(cacheKey))
                .map(value -> (T) value)
                .doOnNext(ignored -> recordCacheMetric("read", "hit"))
                .switchIfEmpty(
                        Mono.fromRunnable(() -> recordCacheMetric("read", "miss"))
                                .then(Mono.empty()))
                .onErrorResume(ex -> {
                    recordCacheMetric("read", "error");
                    log.warn("Product cache read failed for {}", cacheKey, ex);
                    return Mono.empty();
                });
    }

    private Mono<Void> writeCache(String cacheKey, Object result) {
        return Mono.defer(() -> redisOps.opsForValue().set(cacheKey, result, CACHE_EXPIRY))
                .doOnSuccess(ignored -> recordCacheMetric("write", "success"))
                .onErrorResume(ex -> {
                    recordCacheMetric("write", "error");
                    log.warn("Product cache write failed for {}", cacheKey, ex);
                    return Mono.empty();
                })
                .then();
    }

    private Mono<Void> evictProductCache(Long id, String... productCodes) {
        return guardCacheUntilTransactionEnds()
                .then(readGeneration())
                .flatMap(generation ->
                        generationRedis
                                .opsForValue()
                                .increment(CACHE_GENERATION_KEY)
                                .then(deleteCacheEntries(id, productCodes, generation)))
                .doOnError(ex -> {
                    recordCacheMetric("generation", "error");
                    log.warn("Product cache invalidation failed", ex);
                });
    }

    private Mono<Void> guardCacheUntilTransactionEnds() {
        return TransactionSynchronizationManager.forCurrentTransaction()
                .onErrorResume(NoTransactionException.class, ex -> Mono.empty())
                .flatMap(manager -> {
                    String mutation = UUID.randomUUID().toString();
                    manager.registerSynchronization(
                            new TransactionSynchronization() {
                                @Override
                                public Mono<Void> afterCompletion(int status) {
                                    if (status == STATUS_UNKNOWN) {
                                        log.warn(
                                                "Product transaction outcome unknown; retaining cache guard {}",
                                                mutation);
                                        return Mono.empty();
                                    }
                                    return generationRedis
                                            .opsForSet()
                                            .remove(CACHE_MUTATIONS_KEY, mutation)
                                            .doOnError(ex -> {
                                                recordCacheMetric("generation", "error");
                                                log.warn(
                                                        "Product cache guard {} cleanup failed; cache remains bypassed",
                                                        mutation,
                                                        ex);
                                            })
                                            .then();
                                }
                            });
                    return generationRedis.opsForSet().add(CACHE_MUTATIONS_KEY, mutation);
                })
                .then();
    }

    private Mono<Void> deleteCacheEntries(Long id, String[] productCodes, String generation) {
        return Mono.deferContextual(
                        ctx -> {
                            String tenant = resolveTenant(ctx);
                            String[] keys =
                                    Stream.concat(
                                                    Stream.of(productCodes)
                                                            .map(code ->
                                                                    productCodeCacheKey(
                                                                            tenant, code)),
                                                    Stream.of(productIdCacheKey(tenant, id)))
                                            .map(key -> key + ":" + generation)
                                            .distinct()
                                            .toArray(String[]::new);
                            return redisOps.delete(keys);
                        })
                .doOnSuccess(ignored -> recordCacheMetric("evict", "success"))
                .onErrorResume(ex -> {
                    recordCacheMetric("evict", "error");
                    log.warn("Product cache eviction failed; old generation is no longer used", ex);
                    return Mono.empty();
                })
                .then();
    }

    private void recordCacheMetric(String operation, String outcome) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("catalog.cache.operations")
                .tag("operation", operation)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }
}

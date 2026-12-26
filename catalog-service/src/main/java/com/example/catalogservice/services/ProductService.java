/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.catalogservice.services;

import com.example.catalogservice.entities.Product;
import com.example.catalogservice.exception.ProductAlreadyExistsException;
import com.example.catalogservice.exception.ProductNotFoundException;
import com.example.catalogservice.mapper.ProductMapper;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.repositories.ProductCacheGenerationRepository;
import com.example.catalogservice.repositories.ProductRepository;
import com.example.common.dto.PagedResult;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.hypersistence.tsid.TSID;
import io.micrometer.observation.annotation.Observed;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.ReactiveRedisOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

@Service
@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
@Loggable
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private static final Duration CACHE_EXPIRY = Duration.ofMinutes(5);
    private static final String CACHE_KEY_VERSION = "v2";

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final OutboxService outboxService;
    private final ReactiveRedisOperations<String, Object> redisOps;
    private final ProductAvailabilityEnricher productAvailabilityEnricher;

    private final ProductService self;
    private final TSID.Factory tsidFactory;
    private final ProductCacheGenerationRepository productCacheGenerationRepository;

    /**
     * Creates the product service with shared caching and transactional product creation.
     *
     * @param self the Spring proxy used for product saves and creation, or null to use this
     *     instance without proxy interception
     */
    public ProductService(
            ProductRepository productRepository,
            ProductMapper productMapper,
            OutboxService outboxService,
            ReactiveRedisOperations<String, Object> redisOps,
            ProductAvailabilityEnricher productAvailabilityEnricher,
            @Lazy ProductService self,
            TSID.Factory tsidFactory,
            ProductCacheGenerationRepository productCacheGenerationRepository) {
        this.productRepository = productRepository;
        this.productMapper = productMapper;
        this.outboxService = outboxService;
        this.redisOps = redisOps;
        this.productAvailabilityEnricher = productAvailabilityEnricher;
        this.self = self != null ? self : this;
        this.tsidFactory = tsidFactory;
        this.productCacheGenerationRepository = productCacheGenerationRepository;
    }

    private final AsyncCache<String, PagedResult<ProductResponse>> hotPageCache =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofSeconds(20))
                    .maximumSize(200)
                    .recordStats()
                    .buildAsync();

    /**
     * Returns a product page with availability, caching the entire result for five minutes. Redis
     * failures are tolerated; database, missing-generation, and unhandled inventory errors are
     * emitted by the returned Mono.
     *
     * @param pageNo the zero-based page index, at least zero
     * @param pageSize the maximum number of products per page, greater than zero
     * @param sortBy the product property to sort by
     * @param sortDir ascending for "asc" (case-insensitive), descending otherwise
     * @return the cached or loaded page; invalid pagination emits IllegalArgumentException on a
     *     cache miss
     */
    @Observed(name = "product.findAll", contextualName = "find-all-products")
    public Mono<PagedResult<ProductResponse>> findAllProducts(
            int pageNo, int pageSize, String sortBy, String sortDir) {
        if (pageNo <= 1) {
            return Mono.deferContextual(ctx -> {
                String tenant = resolveTenant(ctx);
                String key = tenant + ":" + pageNo + ":" + pageSize + ":" + sortBy + ":" + sortDir;
                return Mono.fromFuture(
                        hotPageCache.get(
                                key,
                                (k, executor) ->
                                        cached(
                                                        t ->
                                                                productsPageCacheKey(
                                                                        t, pageNo, pageSize, sortBy,
                                                                        sortDir),
                                                        () ->
                                                                fetchAllProductsFromDb(
                                                                        pageNo, pageSize, sortBy,
                                                                        sortDir))
                                                .contextWrite(ctx)
                                                .toFuture()));
            });
        }
        return cached(
                tenant -> productsPageCacheKey(tenant, pageNo, pageSize, sortBy, sortDir),
                () -> fetchAllProductsFromDb(pageNo, pageSize, sortBy, sortDir));
    }

    /**
     * Loads a page of active products and enriches it with inventory availability without
     * consulting Redis. Missing inventory entries are treated as out of stock. Database and
     * unhandled inventory errors propagate through the returned Mono.
     *
     * @param pageNo the zero-based page index
     * @return the enriched page, or an empty page when no products are returned
     * @throws IllegalArgumentException if the page index is negative, the page size is not
     *     positive, or the sort property is empty
     */
    private Mono<PagedResult<ProductResponse>> fetchAllProductsFromDb(
            int pageNo, int pageSize, String sortBy, String sortDir) {
        Pageable pageable = createPageable(pageNo, pageSize, sortBy, sortDir);

        return Mono.zip(
                        productRepository.countByDeletedFalse(),
                        productRepository.findAllByDeletedFalse(pageable).collectList())
                .flatMap(tuple -> {
                    long count = tuple.getT1();
                    List<Product> products = tuple.getT2();
                    if (count == 0 || products.isEmpty()) {
                        return Mono.just(
                                new PagedResult<>(
                                        new PageImpl<>(Collections.emptyList(), pageable, count)));
                    }
                    Flux<ProductResponse> productResponseFlux =
                            Flux.fromIterable(products).map(productMapper::toProductResponse);
                    return enrichWithAvailability(productResponseFlux, pageable, count);
                });
    }

    /**
     * Finds a product by ID, caching its details and inventory availability for five minutes. Redis
     * failures are tolerated; database and unhandled inventory errors propagate.
     *
     * @return the product, or an error with ProductNotFoundException if absent or deleted on a
     *     cache miss or IllegalStateException if the shared cache generation is missing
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
     * Finds a product by case-insensitive code, caching its details for five minutes. Redis
     * failures are tolerated; database and unhandled inventory errors propagate.
     *
     * @param fetchInStock whether to refresh availability from inventory, including on cache hits;
     *     otherwise availability remains false
     * @return the product, or an error with ProductNotFoundException if absent or deleted on a
     *     cache miss or IllegalStateException if the shared cache generation is missing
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

    /**
     * Refreshes stock availability, treating an empty inventory response as out of stock. Unhandled
     * inventory errors propagate through the returned Mono.
     */
    private Mono<ProductResponse> fetchInventoryAndUpdateProductResponse(
            ProductResponse productResponse) {
        return productAvailabilityEnricher.enrichWithAvailability(productResponse);
    }

    /**
     * Returns an active product with the same case-insensitive code, or restores a retained product
     * or creates one with a product creation outbox event. Invalidates product caches before
     * emitting the result. Redis deletion failures are suppressed; database, outbox serialization,
     * and cache-generation errors propagate.
     *
     * @return the existing, restored, or created product; a duplicate-key race is recovered by
     *     looking up the existing product, or emits ProductAlreadyExistsException if that lookup is
     *     empty
     */
    // saves product to db and sends message that new product is available for inventory
    @Transactional
    @Observed(name = "product.save", contextualName = "saving-product")
    public Mono<ProductResponse> saveProduct(ProductRequest productRequest) {
        // First, check if product already exists - idempotent approach
        return productRepository
                .findByProductCodeAllIgnoreCaseAndDeletedFalse(productRequest.productCode())
                .map(productMapper::toProductResponse)
                .switchIfEmpty(Mono.defer(() -> self.createAndSaveProduct(productRequest)))
                // Catch DuplicateKeyException from unique constraint violation
                .onErrorResume(
                        DuplicateKeyException.class,
                        e -> {
                            log.info(
                                    "Concurrent save detected for product code: {}",
                                    productRequest.productCode());
                            // Recovery mechanism: fetch the existing product that was concurrently
                            // saved
                            return productRepository
                                    .findByProductCodeAllIgnoreCaseAndDeletedFalse(
                                            productRequest.productCode())
                                    .map(productMapper::toProductResponse)
                                    .switchIfEmpty(
                                            // This should never happen, but just in case
                                            Mono.error(
                                                    new ProductAlreadyExistsException(
                                                            productRequest.productCode())));
                        })
                .delayUntil(p -> evictProductCache(p.id(), p.productCode()));
    }

    /**
     * Restores a deleted product with the same case-insensitive code using the request details,
     * preserving its ID, or creates a new product. Saves a PRODUCT_CREATED outbox event in either
     * case. Database, optimistic locking, and outbox serialization errors propagate through the
     * returned Mono.
     *
     * @return the saved product response
     */
    @Transactional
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
     * Soft deletes an active product, records its deletion in the outbox, and invalidates caches.
     * Redis deletion failures are suppressed; database, outbox serialization, and cache-generation
     * errors propagate.
     *
     * @return completion after deletion and invalidation, or ProductNotFoundException as an error
     *     if the product is absent or already deleted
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
     * Compares the distinct count of active matching codes with the input list size. Matching is
     * case-insensitive; repeated codes can make the result false, and an empty list yields true.
     * Database errors propagate through the returned Mono.
     */
    public Mono<Boolean> productExistsByProductCodes(List<String> productCodes) {
        log.info("checking if products Exists :{}", productCodes);
        return productRepository
                .countDistinctByProductCodeAllIgnoreCaseInAndDeletedFalse(productCodes)
                .map(count -> count == productCodes.size());
    }

    @Observed(name = "product.findById", contextualName = "findById")
    public Mono<ProductResponse> findByIdWithMapping(Long id) {
        return findById(id).map(productMapper::toProductResponse);
    }

    /**
     * Updates an active product, records an update outbox event, and invalidates product caches.
     * Redis deletion failures are suppressed; database, outbox serialization, cache-generation, and
     * optimistic locking errors propagate through the returned Mono.
     *
     * @param id the product ID
     * @param productRequest the updated product details
     * @return the updated product, or ProductNotFoundException as an error if absent or deleted
     */
    @Transactional
    public Mono<ProductResponse> updateProduct(Long id, ProductRequest productRequest) {
        return productRepository
                .findByIdAndDeletedFalse(id)
                .switchIfEmpty(Mono.error(new ProductNotFoundException(id)))
                .flatMap(product -> updateProduct(productRequest, product));
    }

    /**
     * Updates the supplied product in place, saves it, records an update outbox event, and
     * invalidates product caches, including entries for both the previous and current codes. Redis
     * deletion failures are suppressed; database, outbox serialization, and cache-generation errors
     * propagate through the returned Mono.
     *
     * @param productRequest the updated product details
     * @param product the existing product entity
     * @return a Mono emitting the updated ProductResponse
     * @throws org.springframework.dao.OptimisticLockingFailureException if the product was updated
     *     concurrently. This exception propagates to the controller to return an HTTP 409 Conflict
     *     response.
     */
    @Transactional
    public Mono<ProductResponse> updateProduct(ProductRequest productRequest, Product product) {
        String previousProductCode = product.getProductCode();
        // Update the post object with data from postRequest
        productMapper.mapProductWithRequest(productRequest, product);

        // Save the updated post object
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
     * Finds an active product by ID, emitting nothing if absent or deleted. Database errors
     * propagate through the returned Mono.
     */
    public Mono<Product> findById(Long id) {
        return this.productRepository.findByIdAndDeletedFalse(id);
    }

    /**
     * Returns a page of active products whose name or description contains the term, ignoring case,
     * enriched with inventory availability. Missing inventory is out of stock. Database and
     * unhandled inventory errors propagate through the returned Mono.
     *
     * @param pageNo zero-based page index
     * @param pageSize positive maximum number of products to return
     * @param sortBy product property to sort by
     * @param sortDir ascending for "asc" (case-insensitive), descending otherwise
     * @return the matching page; totals use the fetched page size rather than all matches
     * @throws IllegalArgumentException if the page index is negative, the page size is not
     *     positive, or the sort property is empty
     */
    public Mono<PagedResult<ProductResponse>> searchProductsByTerm(
            String term, int pageNo, int pageSize, String sortBy, String sortDir) {
        Pageable pageable = createPageable(pageNo, pageSize, sortBy, sortDir);

        Flux<Product> productFlux =
                productRepository
                        .findByProductNameContainingIgnoreCaseAndDeletedFalseOrDescriptionContainingIgnoreCaseAndDeletedFalse(
                                term, term, pageable);

        return processSearchResults(productFlux, pageable);
    }

    /**
     * Returns an active product page within the inclusive price range, enriched with inventory
     * availability. Missing inventory entries, including those omitted by the inventory fallback,
     * are out of stock. Database and unhandled inventory errors propagate through the returned
     * Mono.
     *
     * @param minPrice inclusive lower unit-price bound
     * @param maxPrice inclusive upper unit-price bound
     * @param pageNo zero-based page index
     * @param pageSize maximum number of products to return, greater than zero
     * @param sortBy product property to sort by
     * @param sortDir ascending for "asc" (case-insensitive), descending otherwise
     * @return the matching page; pagination totals use the fetched page size rather than a count of
     *     all matches
     * @throws IllegalArgumentException if the page index is negative, the page size is not
     *     positive, or the sort property is empty
     */
    public Mono<PagedResult<ProductResponse>> searchProductsByPriceRange(
            BigDecimal minPrice,
            BigDecimal maxPrice,
            int pageNo,
            int pageSize,
            String sortBy,
            String sortDir) {
        Pageable pageable = createPageable(pageNo, pageSize, sortBy, sortDir);

        Flux<Product> productFlux =
                productRepository.findByPriceBetweenAndDeletedFalse(minPrice, maxPrice, pageable);
        return processSearchResults(productFlux, pageable);
    }

    private Pageable createPageable(int pageNo, int pageSize, String sortBy, String sortDir) {
        Sort sort =
                sortDir.equalsIgnoreCase(Sort.Direction.ASC.name())
                        ? Sort.by(sortBy).ascending()
                        : Sort.by(sortBy).descending();
        return PageRequest.of(pageNo, pageSize, sort);
    }

    /**
     * Returns a page of case-insensitive name matches, or description matches within the inclusive
     * price range, enriched with inventory availability. Deleted products are excluded from both
     * branches. Name matches are not price-filtered. Missing inventory entries, including those
     * omitted by the inventory fallback, are out of stock. Database and unhandled inventory errors
     * propagate through the returned Mono.
     *
     * @param term text to match in the product name or description
     * @param minPrice inclusive lower unit-price bound
     * @param maxPrice inclusive upper unit-price bound
     * @param pageNo zero-based page index
     * @param pageSize maximum number of products to return, greater than zero
     * @param sortBy product property to sort by
     * @param sortDir ascending for "asc" (case-insensitive), descending otherwise
     * @return the matching page; pagination totals use the fetched page size rather than a count of
     *     all matches
     * @throws IllegalArgumentException if the page index is negative, the page size is not
     *     positive, or the sort property is empty
     */
    public Mono<PagedResult<ProductResponse>> searchProductsByTermAndPriceRange(
            String term,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            int pageNo,
            int pageSize,
            String sortBy,
            String sortDir) {
        Pageable pageable = createPageable(pageNo, pageSize, sortBy, sortDir);

        Flux<Product> productFlux =
                productRepository
                        .findByProductNameContainingIgnoreCaseAndDeletedFalseOrDescriptionContainingIgnoreCaseAndPriceBetweenAndDeletedFalse(
                                term, term, minPrice, maxPrice, pageable);

        return processSearchResults(productFlux, pageable);
    }

    private Mono<PagedResult<ProductResponse>> processSearchResults(
            Flux<Product> productFlux, Pageable pageable) {
        return productFlux
                .collectList()
                .flatMap(products -> {
                    if (products.isEmpty()) {
                        return Mono.just(
                                new PagedResult<>(
                                        new PageImpl<>(Collections.emptyList(), pageable, 0)));
                    }

                    Flux<ProductResponse> productResponseFlux =
                            Flux.fromIterable(products).map(productMapper::toProductResponse);

                    return enrichWithAvailability(
                            productResponseFlux, pageable, (long) products.size());
                });
    }

    /**
     * Helper method to enrich product responses with availability information from the inventory
     * service. This method centralizes the logic used in both findAllProducts and
     * processSearchResults.
     *
     * @param productResponseFlux Flux of product responses to be enriched
     * @param pageable Pagination information
     * @param totalCount Total count of items for pagination (optional, uses product list size if
     *     null)
     * @return Mono of PagedResult with enriched product responses
     */
    private Mono<PagedResult<ProductResponse>> enrichWithAvailability(
            Flux<ProductResponse> productResponseFlux, Pageable pageable, Long totalCount) {
        return productAvailabilityEnricher.enrichWithAvailability(
                productResponseFlux, pageable, totalCount);
    }

    private String resolveTenant(ContextView contextView) {
        return TenantContext.getFromReactorContext(contextView).orElse("default");
    }

    private String productsPageCacheKey(
            String tenant, int pageNo, int pageSize, String sortBy, String sortDir) {
        return CACHE_KEY_VERSION
                + ":"
                + tenant
                + ":products:"
                + pageNo
                + "_"
                + pageSize
                + "_"
                + sortBy
                + "_"
                + sortDir.toLowerCase(Locale.ROOT);
    }

    private String productIdCacheKey(String tenant, Long id) {
        return CACHE_KEY_VERSION + ":" + tenant + ":product:" + id;
    }

    /**
     * Builds a generation-free, tenant-scoped cache key using locale-independent lowercase product
     * codes.
     */
    private String productCodeCacheKey(String tenant, String productCode) {
        return CACHE_KEY_VERSION
                + ":"
                + tenant
                + ":productCode:"
                + productCode.toLowerCase(Locale.ROOT);
    }

    // Option A (distributed cache generation):
    // Store the shared generation counter in Redis so concurrent writes use atomic INCR instead of
    // contending on a single PostgreSQL row lock (product_cache_generation.id = 1).
    // Reads go through a short-TTL (5s) local Caffeine AsyncCache to avoid a round-trip per lookup;
    // the writing pod invalidates its local entry immediately after INCR.
    // On Redis cold start/flush or failure, both reads and writes fall back to PostgreSQL so
    // replicas stay consistent and invalidation is never silently lost.
    private static final String CACHE_GENERATION_REDIS_KEY = "products:cache:generation";

    private final AsyncCache<String, String> cacheGenerationCache =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofSeconds(5))
                    .maximumSize(1)
                    .recordStats()
                    .buildAsync();

    /**
     * Reads the shared product cache generation from a short-TTL Caffeine AsyncCache backed by
     * Redis (falling back to PostgreSQL on a cold start or Redis failure) so reads avoid a DB
     * round-trip and stay consistent across replicas.
     */
    private Mono<String> cacheGeneration() {
        return Mono.fromFuture(
                cacheGenerationCache.get(
                        "current",
                        (k, executor) ->
                                Mono.defer(
                                                () -> {
                                                    if (redisOps.opsForValue() == null) {
                                                        return Mono.empty();
                                                    }
                                                    return redisOps.opsForValue()
                                                            .get(CACHE_GENERATION_REDIS_KEY)
                                                            .map(Object::toString);
                                                })
                                        .onErrorResume(ex -> {
                                            log.warn(
                                                    "Redis cache generation read failed;"
                                                            + " falling back to DB",
                                                    ex);
                                            return Mono.empty();
                                        })
                                        .switchIfEmpty(
                                                productCacheGenerationRepository
                                                        .findCacheGeneration()
                                                        .switchIfEmpty(
                                                                Mono.error(
                                                                        new IllegalStateException(
                                                                                "Missing product"
                                                                                        + " cache"
                                                                                        + " generation"))))
                                        .toFuture()));
    }

    /**
     * Reads the current tenant and generation on each subscription and loads from the source on a
     * cache miss. Redis read failures count as misses, and write failures do not discard source
     * results. Generation lookup and source errors propagate; empty results and errors are not
     * cached.
     *
     * @param keyBuilder builds the versioned, tenant-scoped cache key without its generation suffix
     * @param source supplies the value on a miss; emitted values are cached for five minutes
     * @return the cached value or the source result
     */
    private <T> Mono<T> cached(Function<String, String> keyBuilder, Supplier<Mono<T>> source) {
        return Mono.deferContextual(ctx -> {
            String tenant = resolveTenant(ctx);
            String key = keyBuilder.apply(tenant);
            return cacheGeneration()
                    .flatMap(generation -> {
                        String cacheKey = key + ":" + generation;
                        return this.<T>readCache(cacheKey)
                                .switchIfEmpty(
                                        Mono.defer(source)
                                                .flatMap(result ->
                                                        writeCache(cacheKey, result)
                                                                .thenReturn(result)));
                    });
        });
    }

    /**
     * Reads a value using a key that includes its generation suffix.
     *
     * @return the cached value, or an empty Mono for a missing entry or Redis read failure
     */
    @SuppressWarnings("unchecked")
    private <T> Mono<T> readCache(String cacheKey) {
        return Mono.defer(() -> redisOps.opsForValue().get(cacheKey))
                .map(value -> (T) value)
                .onErrorResume(ex -> {
                    log.warn("Product cache read failed for {}", cacheKey, ex);
                    return Mono.empty();
                });
    }

    /**
     * Attempts to cache a value for five minutes using a key that includes its generation suffix.
     * Completes without a value and suppresses Redis write errors.
     */
    private Mono<Void> writeCache(String cacheKey, Object result) {
        return Mono.defer(() -> redisOps.opsForValue().set(cacheKey, result, CACHE_EXPIRY))
                .onErrorResume(ex -> {
                    log.warn("Product cache write failed for {}", cacheKey, ex);
                    return Mono.empty();
                })
                .then();
    }

    /**
     * Rotates the shared database generation in the caller's transaction to invalidate all product
     * caches, then attempts to delete this product's entries in the previous generation. Redis
     * deletion errors are suppressed; database errors propagate.
     *
     * @param productCodes the current and any previous product codes whose entries should be
     *     deleted
     * @return completion after invalidation, or IllegalStateException as an error if the generation
     *     is missing or its update does not affect exactly one row
     */
    private Mono<Void> evictProductCache(Long id, String... productCodes) {
        // Atomically bump the shared generation in Redis (INCR) to avoid single-row PostgreSQL
        // lock contention across concurrent writes while keeping all replicas in sync.
        // Fall back to rotating the DB generation row if Redis is unavailable.
        return Mono.defer(() ->
                cacheGeneration()
                        .flatMap(generation -> {
                            Mono<Void> rotateGeneration =
                                    Mono.defer(
                                                    () -> {
                                                        if (redisOps.opsForValue() == null) {
                                                            return Mono.error(
                                                                    new IllegalStateException(
                                                                            "Redis value ops unavailable"));
                                                        }
                                                        return redisOps.opsForValue()
                                                                .setIfAbsent(
                                                                        CACHE_GENERATION_REDIS_KEY,
                                                                        String.valueOf(
                                                                                System
                                                                                        .currentTimeMillis()))
                                                                .then(
                                                                        redisOps.opsForValue()
                                                                                .increment(
                                                                                        CACHE_GENERATION_REDIS_KEY))
                                                                .then();
                                                    })
                                            .onErrorResume(ex -> {
                                                log.warn(
                                                        "Redis cache generation INCR"
                                                                + " failed; falling back to"
                                                                + " DB",
                                                        ex);
                                                return productCacheGenerationRepository
                                                        .updateCacheGeneration(
                                                                UUID.randomUUID().toString())
                                                        .filter(updated -> updated == 1)
                                                        .switchIfEmpty(
                                                                Mono.error(
                                                                        new IllegalStateException(
                                                                                "Missing"
                                                                                        + " product"
                                                                                        + " cache"
                                                                                        + " generation")))
                                                        .then();
                                            });
                            return rotateGeneration
                                    .doFinally(s ->
                                            cacheGenerationCache
                                                    .synchronous()
                                                    .invalidate("current"))
                                    .then(deleteCacheEntries(id, productCodes, generation));
                        }));
    }

    /**
     * Attempts to delete the ID and code cache entries for a product, suppressing Redis errors.
     * Page entries remain until expiration.
     *
     * @param generation the generation whose entries should be deleted
     * @return completion without a value, even if Redis deletion fails
     */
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
                .onErrorResume(ex -> {
                    log.warn("Product cache eviction failed; old generation is no longer used", ex);
                    return Mono.empty();
                })
                .then();
    }
}

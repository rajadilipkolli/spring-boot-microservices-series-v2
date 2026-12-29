/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.dto.OrderDto;
import com.example.common.dto.PagedResult;
import com.example.common.logging.LogSanitizer;
import com.example.common.logging.Loggable;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.exception.OrderNotFoundException;
import com.example.orderservice.exception.ProductNotFoundException;
import com.example.orderservice.mapper.OrderMapper;
import com.example.orderservice.model.OrderOutboxEvent;
import com.example.orderservice.model.request.OrderItemRequest;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.model.response.ProductVerificationResult;
import com.example.orderservice.repositories.OrderRepository;
import com.example.orderservice.services.search.OrderSearchStrategy;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.annotation.Observed;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Core order management service. Handles paginated listing, creation (single and batch), retrieval,
 * update, soft-delete, and full-text search of orders. Product existence is validated against the
 * catalog service before each save. Persisted orders are published as outbox events for downstream
 * processing. Idempotent creation is supported via {@link OrderCreationIdempotency}. Optimistic
 * locking conflicts during update and delete are automatically retried once.
 */
@Service
@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
@Loggable
@Observed(name = "orderService")
public class OrderService {

    private static final int PRODUCT_VALIDATION_BATCH_SIZE = 25;
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final OrderCreationIdempotency orderCreationIdempotency;
    private final OrderMapper orderMapper;
    private final ProductVerificationPort catalogService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Counter ordersCreatedCounter;
    private final List<OrderSearchStrategy> searchStrategies;

    /**
     * Creates an order service with its persistence, mapping, catalog, event, transaction, and
     * meter collaborators.
     *
     * @param orderRepository repository used to access orders
     * @param orderCreationIdempotency storage for the original keyed creation response
     * @param orderMapper mapper between order API models and entities
     * @param catalogService service used to validate products
     * @param eventPublisher publisher for persisted order events
     * @param transactionTemplate template used to run persistence operations in a transaction
     * @param meterRegistry registry used to publish business metrics
     * @param searchStrategies registered search strategies
     */
    public OrderService(
            OrderRepository orderRepository,
            OrderCreationIdempotency orderCreationIdempotency,
            OrderMapper orderMapper,
            ProductVerificationPort catalogService,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            MeterRegistry meterRegistry,
            List<OrderSearchStrategy> searchStrategies) {
        this.orderRepository = orderRepository;
        this.orderCreationIdempotency = orderCreationIdempotency;
        this.orderMapper = orderMapper;
        this.catalogService = catalogService;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.ordersCreatedCounter = meterRegistry.counter("orders_created");
        this.searchStrategies = searchStrategies != null ? searchStrategies : List.of();
    }

    /**
     * Finds a page of orders using the requested sort order.
     *
     * @param pageNo zero-based page number
     * @param pageSize number of orders per page
     * @param sortBy order property to sort by
     * @param sortDir "asc" ignoring case for ascending order; any other non-null value selects
     *     descending order
     * @return the requested page of order responses with a one-based response page number
     * @throws IllegalArgumentException if pageNo is negative, pageSize is less than one, or sortBy
     *     is null or blank
     * @throws NullPointerException if sortDir is null
     * @see #findAllOrders(Pageable)
     */
    public PagedResult<OrderResponse> findAllOrders(
            int pageNo, int pageSize, String sortBy, String sortDir) {
        Sort sort =
                sortDir.equalsIgnoreCase(Sort.Direction.ASC.name())
                        ? Sort.by(sortBy).ascending()
                        : Sort.by(sortBy).descending();

        return findAllOrders(PageRequest.of(pageNo, pageSize, sort));
    }

    /**
     * Finds a page of orders preserving every requested sort order.
     *
     * @param pageable pagination and sorting options
     * @return the requested page of order responses with a one-based response page number
     * @throws org.springframework.dao.DataAccessException if a repository operation fails
     * @throws java.util.concurrent.CompletionException if asynchronous response mapping fails
     */
    public PagedResult<OrderResponse> findAllOrders(Pageable pageable) {
        // Error:: JpaSystem firstResult/maxResults specified with collection fetch. In memory
        // pagination was about to be applied. Failing because 'Fail on pagination over collection
        // fetch' is enabled.
        // To fix above error Fetches only ParentEntities ids and then using keys fetch Data.
        Page<Long> page = orderRepository.findAllOrders(pageable);
        return getOrderResponsePagedResult(page);
    }

    /**
     * Finds an order by its identifier.
     *
     * @param id order identifier
     * @return the order, or an empty optional if it does not exist
     */
    public Optional<Order> findOrderById(Long id) {
        return orderRepository.findOrderById(id);
    }

    /**
     * Validates and saves an order, then publishes its persisted representation.
     *
     * @param orderRequest order to save
     * @return the persisted order response
     * @throws ProductNotFoundException if a requested product does not exist or is out of stock
     */
    public OrderResponse saveOrder(OrderRequest orderRequest) {
        validateProducts(orderRequest);
        return transactionTemplate.execute(_ -> persistOrder(orderRequest));
    }

    /** Creates an order once per tenant and key, returning the original response on retries. */
    public OrderResponse saveOrder(OrderRequest orderRequest, String idempotencyKey) {
        return transactionTemplate.execute(_ ->
                orderCreationIdempotency.createOrReplay(
                        idempotencyKey,
                        () -> {
                            validateProducts(orderRequest);
                            return persistOrder(orderRequest);
                        }));
    }

    private void validateProducts(OrderRequest orderRequest) {
        List<String> productCodes =
                orderRequest.items().stream()
                        .map(OrderItemRequest::productCode)
                        .map(String::toUpperCase)
                        .toList();
        if (!productsExistsAndInStock(productCodes).exists()) {
            throw new ProductNotFoundException(productCodes);
        }
    }

    /**
     * Persists an order and publishes its persisted representation with a new random attempt ID.
     *
     * @param orderRequest order to persist
     * @return the persisted order response
     */
    private OrderResponse persistOrder(OrderRequest orderRequest) {
        Order orderEntity = this.orderMapper.orderRequestToEntity(orderRequest);
        Order savedOrder = this.orderRepository.save(orderEntity);
        OrderDto persistedOrderDto =
                this.orderMapper.toDto(savedOrder).withAttemptId(UUID.randomUUID().toString());
        // Should send persistedOrderDto as it contains OrderId used for subsequent processing
        eventPublisher.publishEvent(
                OrderOutboxEvent.of(persistedOrderDto, savedOrder.getTenantId()));
        this.ordersCreatedCounter.increment();
        return this.orderMapper.toResponse(savedOrder);
    }

    /**
     * Validates and saves a batch of orders, then publishes each persisted order.
     *
     * @param orderRequests orders to save
     * @return the persisted order responses
     * @throws ProductNotFoundException if a requested product does not exist or is out of stock
     */
    public List<OrderResponse> saveBatchOrders(List<OrderRequest> orderRequests) {
        // Collect all product codes to validate
        List<String> allProductCodes =
                orderRequests.stream()
                        .flatMap(order -> order.items().stream())
                        .map(OrderItemRequest::productCode)
                        .map(String::toUpperCase)
                        .distinct()
                        .toList();
        // TODO once Catalog-service migrates to QUERY HttpMethod we should change below
        // implementation to validate all product codes in a single call instead of batch processing
        boolean allProductsExist =
                IntStream.iterate(
                                0,
                                index -> index < allProductCodes.size(),
                                index -> index + PRODUCT_VALIDATION_BATCH_SIZE)
                        .mapToObj(start ->
                                allProductCodes.subList(
                                        start,
                                        Math.min(
                                                start + PRODUCT_VALIDATION_BATCH_SIZE,
                                                allProductCodes.size())))
                        .allMatch(productBatch -> productsExistsAndInStock(productBatch).exists());

        if (allProductsExist) {
            log.debug(
                    "All ProductCodes exist in db, proceeding with batch save: {}",
                    LogSanitizer.sanitizeCollection(allProductCodes));
            return transactionTemplate.execute(_ -> persistBatchOrders(orderRequests));
        } else {
            log.debug(
                    "One or more product codes do not exist in db: {}",
                    LogSanitizer.sanitizeCollection(allProductCodes));
            throw new ProductNotFoundException(allProductCodes);
        }
    }

    /**
     * Persists a batch of orders and publishes each persisted representation with a new random
     * attempt ID per order.
     *
     * @param orderRequests orders to persist
     * @return the persisted order responses
     */
    private List<OrderResponse> persistBatchOrders(List<OrderRequest> orderRequests) {
        List<Order> orderEntities =
                orderRequests.stream().map(this.orderMapper::orderRequestToEntity).toList();

        List<Order> savedOrders = this.orderRepository.saveAll(orderEntities);

        // Publish an OrderCreatedEvent per saved order; Kafka dispatch happens in
        // OrderEventPublisher
        savedOrders.forEach(order -> {
            OrderDto dto = orderMapper.toDto(order).withAttemptId(UUID.randomUUID().toString());
            eventPublisher.publishEvent(OrderOutboxEvent.of(dto, order.getTenantId()));
        });

        this.ordersCreatedCounter.increment(savedOrders.size());
        return savedOrders.stream().map(this.orderMapper::toResponse).toList();
    }

    /**
     * Checks whether the requested products exist through the product verification port.
     *
     * @param productIds product identifiers to check
     * @return the catalog product-existence response
     */
    private ProductVerificationResult productsExistsAndInStock(List<String> productIds) {
        return catalogService.productsExistsByCodes(productIds);
    }

    /**
     * Marks an active order as deleted while retaining its items and status for ongoing processing.
     * Persistence failures propagate.
     *
     * @throws OrderNotFoundException if the order is absent or already deleted
     */
    public void deleteOrderById(Long id) {
        TransactionCallback<Void> delete =
                _ -> {
                    Order order =
                            orderRepository
                                    .findByIdAndDeletedFalse(id)
                                    .orElseThrow(() -> new OrderNotFoundException(id));
                    order.setDeleted(true);
                    orderRepository.save(order);
                    return null;
                };
        executeOrderAction(delete, delete);
    }

    /**
     * Applies the update to the supplied order entity and persists it. On an optimistic locking
     * conflict the entity is re-fetched from the repository and the update is retried once.
     *
     * @param orderRequest updated order data
     * @param orderObj the loaded entity to update
     * @return the updated order response
     * @throws OrderNotFoundException if the order is absent when re-fetched after a conflict
     */
    public OrderResponse updateOrder(OrderRequest orderRequest, Order orderObj) {
        return executeOrderAction(
                _ -> applyOrderUpdate(orderRequest, orderObj),
                _ -> {
                    Long id = orderObj.getId();
                    Order currentOrder =
                            orderRepository
                                    .findOrderById(id)
                                    .orElseThrow(() -> new OrderNotFoundException(id));
                    return applyOrderUpdate(orderRequest, currentOrder);
                });
    }

    private <T> T executeOrderAction(TransactionCallback<T> action, TransactionCallback<T> retry) {
        // An enclosing transaction owns rollback and must retry the whole unit of work.
        boolean joinsTransaction = TransactionSynchronizationManager.isActualTransactionActive();
        try {
            return transactionTemplate.execute(action);
        } catch (OptimisticLockingFailureException ex) {
            if (joinsTransaction) {
                throw ex;
            }
            // execute() has completed rollback, including when the conflict surfaced at commit.
            return transactionTemplate.execute(retry);
        }
    }

    private OrderResponse applyOrderUpdate(OrderRequest orderRequest, Order orderObj) {
        this.orderMapper.updateOrderFromOrderRequest(orderRequest, orderObj);
        Order persistedOrder = this.orderRepository.save(orderObj);
        return this.orderMapper.toResponse(persistedOrder);
    }

    /**
     * Looks up an order by its primary key without restriction on deleted status.
     *
     * @param id order identifier
     * @return the order entity, or an empty optional when absent
     */
    public Optional<Order> findById(Long id) {
        return orderRepository.findById(id);
    }

    /**
     * Looks up an order by its primary key and maps it to a response without restriction on deleted
     * status.
     *
     * @param id order identifier
     * @return the mapped order response, or an empty optional when absent
     */
    public Optional<OrderResponse> findOrderByIdAsResponse(Long id) {
        return orderRepository.findOrderById(id).map(this.orderMapper::toResponse);
    }

    /**
     * Returns a page of orders belonging to the specified customer.
     *
     * @param customerId customer whose orders to return
     * @param pageable pagination and sorting options
     * @return matching order responses and pagination metadata with a one-based page number
     */
    public PagedResult<OrderResponse> getOrdersByCustomerId(Long customerId, Pageable pageable) {
        // Error:: JpaSystem firstResult/maxResults specified with collection fetch. In memory
        // pagination was about to be applied. Failing because 'Fail on pagination over collection
        // fetch' is enabled.
        // To fix above error Fetches only ParentEntities ids and then using keys fetch Data.
        Page<Long> page = orderRepository.findAllOrdersByCustomerId(customerId, pageable);
        // fetching parentAlongWithChildEntries
        return getOrderResponsePagedResult(page);
    }

    /**
     * Loads orders with their items and maps them to responses in the order of the supplied IDs.
     *
     * @param page ordered IDs and pagination metadata from the repository
     * @return order responses with the original pagination metadata and a one-based page number
     */
    private PagedResult<OrderResponse> getOrderResponsePagedResult(Page<Long> page) {
        if (page.isEmpty()) {
            return new PagedResult<>(page, List.of());
        }
        // fetching parent along With ChildEntries
        List<Order> ordersWithOrderItems = orderRepository.findByIdIn(page.getContent());
        Map<Long, Integer> positions = new HashMap<>();
        for (int i = 0; i < page.getContent().size(); i++) {
            positions.put(page.getContent().get(i), i);
        }
        // Mapping Order to OrderDTO CompletableFuture
        List<CompletableFuture<OrderResponse>> completableFutureList =
                ordersWithOrderItems.stream()
                        .sorted(Comparator.comparingInt(order -> positions.get(order.getId())))
                        .map(order ->
                                CompletableFuture.supplyAsync(
                                        () -> this.orderMapper.toResponse(order)))
                        .toList();
        // Joining all completable Future to get DTOs
        List<OrderResponse> orderListDto =
                completableFutureList.stream().map(CompletableFuture::join).toList();
        return new PagedResult<>(page, orderListDto);
    }

    /**
     * Searches order IDs with the first registered strategy that supports the mode and loads the
     * matching orders as a page of responses. Returns an empty page if no strategy supports it.
     *
     * @param term text to search for in source, delivery address, and item product codes
     * @param mode search mode; the supplied strategies select trigram matching for "similarity",
     *     ignoring case, and keyword matching otherwise
     * @param customerId customer to filter by, or null for all customers
     * @param status status to filter by, or null for all statuses
     * @param threshold for the supplied similarity strategy, an additional cutoff defaulting to 0.3
     *     when null; ignored by the supplied keyword strategy
     * @param pageable pagination options
     * @return matching order responses and pagination metadata with a one-based page number
     */
    public PagedResult<OrderResponse> searchOrders(
            String term,
            String mode,
            Long customerId,
            OrderStatus status,
            Double threshold,
            Pageable pageable) {

        Page<Long> page =
                searchStrategies.stream()
                        .filter(strategy -> strategy.supports(mode))
                        .findFirst()
                        .map(strategy ->
                                strategy.search(term, customerId, status, threshold, pageable))
                        .orElse(Page.empty(pageable));

        return getOrderResponsePagedResult(page);
    }
}

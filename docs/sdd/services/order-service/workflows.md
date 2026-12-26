# Workflows Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

## 1. Create Order Workflow
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b32aecd223f037da042c11bf14186a825b70df885a2ec6f3002a125fa06383b6 -->

1. Client sends `POST /order-service/api/orders` with `OrderRequest` and optional `Idempotency-Key`.
2. Only a nonblank `Idempotency-Key` receives idempotency protection. The controller strips surrounding whitespace, then `OrderCreationIdempotency#createOrReplay` claims `(tenant_id, sha256(key))` in `order_creation_keys` within the transaction; on conflict, it replays the stored `OrderResponse`. A missing or blank key bypasses the claim and replay logic, so a repeated request can create another order.
3. `CatalogService#productsExistsByCodes` verifies product codes against `catalog-service` (Resilience4j circuit breaker).
4. `Order` (`status = NEW`) and `OrderItem` rows are persisted via `OrderRepository`.
5. `OrderOutboxEvent` (wrapping `OrderDto` with `attemptId` and `tenantId`) is recorded in the Spring Modulith outbox (`event_publication`) in the same transaction as the order.
6. After the transaction commits, the controller returns `201 Created` with `Location: /api/orders/{id}`.
7. After commit, Spring Modulith delivers the event asynchronously to the Kafka topic `orders`, independently of the HTTP response. Receiving `201 Created` does not guarantee the Kafka record is already available.

<!-- /coderabbit-ai-generated:v1 -->

## 2. Saga Join & Reconciliation Workflow
1. `payment-service` and `inventory-service` consume `orders` and emit responses to `payment-orders` and `stock-orders` with matching `orderId`, `attemptId`, and tenant header.
2. `KafkaStreamsConfig#correlateByAttempt` filters valid records, captures validated `tenantId` into `TenantOrder`, keys by `tenantId:orderId:attemptId`, and repartitions to `payment-orders-by-attempt-tenant` / `stock-orders-by-attempt-tenant`.
3. Windowed join (`30s` time difference + `30s` grace) invokes `confirmForMatchingTenant`, binding `TenantContext` and calling `OrderManageService#confirm`.
4. `OrderManageService#confirm` updates `orders` status/source if still `NEW`, increments `orders_completed` or `orders_failed`, and returns the reconciled `OrderDto` (or `null` if already terminal).
5. `TenantHeaderPublishingProcessor` restores the tenant header and publishes the result keyed by `orderId` to `orders`.

## 3. Stuck `NEW` Order Retry Workflow
1. JobRunr triggers `OrderRetryScheduler#retryNewOrders` every minute (`*/1 * * * *`).
2. `OrderRetryService#retryNewOrders` calls `find_retryable_new_orders(now - 5m)` (`SECURITY DEFINER`).
3. For each `(id, tenant_id)`, binds `TenantContext`, opens a `REQUIRES_NEW` transaction, generates a new `attemptId`, publishes `OrderOutboxEvent`, and updates `lastModifiedDate`.

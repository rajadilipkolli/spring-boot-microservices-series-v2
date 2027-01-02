# Functional Requirements Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

| ID | Capability | Endpoint / Trigger | Primary Source |
| :--- | :--- | :--- | :--- |
| `ORD-FR-001` | Create Order (with optional idempotency) | `POST /api/orders` | `OrderController#createOrder`, `OrderCreationIdempotency` |
| `ORD-FR-002` | List Orders (paginated) | `GET /api/orders` | `OrderController#getAllOrders`, `OrderService#findAllOrders` |
| `ORD-FR-003` | Get Order by ID (Resilience4j protected) | `GET /api/orders/{id}` | `OrderController#getOrderById` |
| `ORD-FR-004` | List Orders by Customer | `GET /api/orders/customer/{id}` | `OrderController#ordersByCustomerId` |
| `ORD-FR-005` | Search Orders (`keyword` / `similarity`) | `QUERY /api/orders/search` | `OrderController#searchOrders`, `OrderSearchRepository` |
| `ORD-FR-006` | Update Order | `PUT /api/orders/{id}` | `OrderController#updateOrder` |
| `ORD-FR-007` | Soft-Delete Order | `DELETE /api/orders/{id}` | `OrderController#deleteOrder` |
| `ORD-FR-008` | Generate Mock Orders | `POST /api/orders/generate` | `OrderController#createMockOrders`, `OrderGeneratorService` |
| `ORD-FR-009` | Verify Products in Catalog | Internal on create/update | `CatalogService`, `CatalogServiceProxy` |
| `ORD-FR-010` | Reconcile Payment & Stock Saga | Kafka Streams join | `KafkaStreamsConfig`, `OrderManageService` |
| `ORD-FR-011` | Retry Stuck `NEW` Orders | JobRunr cron `*/1 * * * *` | `OrderRetryScheduler`, `OrderRetryService` |

---

## Key Behavioral Scenarios

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:71e8f6373e3b706bde7090305753cf8d3f75c4801f96f3e00f7083790e9b2615 -->

- **`ORD-FR-001`**: Given a valid `OrderRequest` (and optional `Idempotency-Key`), when `POST /api/orders` is called, then the service verifies products via `ProductVerificationPort`, persists the `Order` (`status = NEW`) and `OrderOutboxEvent` in the same transaction, and returns `201 Created` with `Location: /api/orders/{id}`. Replaying the same `Idempotency-Key` within the same tenant returns the stored `OrderResponse`.
- **`ORD-FR-003`**: Given an order ID and optional `delay` (seconds), when `GET /api/orders/{id}` executes, it returns `200 OK` or `404 Not Found`. The circuit breaker and rate limiter use `default`; the bulkhead uses `order-api`. In Config Server deployments, `OrderNotFoundException` does not count toward the circuit breaker failure rate. If a resilience control triggers the circuit breaker fallback, `hardcodedResponse` returns `503 Service Unavailable` with `OrderResponse.emptyResponse(id)`.
- **`ORD-FR-005`**: Given `term`, `mode=keyword|similarity`, optional `customerId`, `status`, and `threshold` (`0.0..1.0`), returns `200 OK` with `PagedResult<OrderResponse>`.
- **`ORD-FR-007`**: Given an active order ID, marks `deleted = true` and returns `202 Accepted`. Missing or already deleted orders throw `OrderNotFoundException` (`404`).
- **`ORD-FR-008`**: Given a required `Idempotency-Key` header and optional `batchSize` (`1..10000`), invokes `OrderGeneratorService#generateOrders` with the active tenant ID and returns `GenericResponse(true)`.
- **`ORD-FR-010`**: Joins `payment-orders` and `stock-orders` by `tenantId:orderId:attemptId` within a 30s window + 30s grace period, calls `OrderManageService#confirm`, and emits non-null outcomes back to `orders` with the tenant header restored.
- **`ORD-FR-011`**: Every minute, `OrderRetryScheduler#retryNewOrders` invokes `OrderRetryService#retryNewOrders`, which fetches `NEW` orders unmodified for more than 5 minutes via `find_retryable_new_orders`, binds each order's tenant context, assigns a new `attemptId`, publishes a new `OrderOutboxEvent`, and updates `lastModifiedDate`.

<!-- /coderabbit-ai-generated:v1 -->

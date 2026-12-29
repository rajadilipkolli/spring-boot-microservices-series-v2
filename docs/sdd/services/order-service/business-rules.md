# Business Rules Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

This document specifies the domain invariants, state transition constraints, tenant isolation rules, and idempotency guarantees governing `order-service`.

---

## 1. Business Rules Index

| ID | Title | Enforcement Level | Evidence Status | Primary Source Reference |
| :--- | :--- | :--- | :--- | :--- |
| `ORD-BR-001` | Valid Order State Transitions | Java Domain Entity | Verified | `Order.java` |
| `ORD-BR-002` | Unique Product Per Order | Database Unique Constraint | Verified | `01-create_orders_table.xml` |
| `ORD-BR-003` | Saga Outcome Reconciliation Matrix | Java Domain Service | Verified | `OrderManageService#getOrderDto` |
| `ORD-BR-004` | Attempt-Scoped & Tenant-Matched Join | Kafka Streams Topology | Verified | `KafkaStreamsConfig#correlateByAttempt` |
| `ORD-BR-005` | Transactional Idempotency Key Replay | PostgreSQL `ON CONFLICT` | Verified | `OrderCreationIdempotency#createOrReplay` |
| `ORD-BR-006` | Strict PostgreSQL Row-Level Security | Database RLS + `app_runtime` | Verified | `07-harden-order-rls-and-runtime-role.sql` |
| `ORD-BR-007` | Soft Deletion Preserves In-Flight Sagas | JPA Update Query | Verified | `OrderManageService#confirm` |
| `ORD-BR-008` | Similarity Search Threshold Bounds | REST Controller Validation | Verified | `OrderController#searchOrders` |

---

## 2. Business Rule Specifications

### ORD-BR-001: Valid Order State Transitions
- **Statement**: Only orders in `NEW` status may transition to `CONFIRMED`, `ROLLBACK`, `REJECTED`, or `FAILED`. Transitioning to `CONFIRMED` clears `source`; failure transitions record `source`. Terminal states are `CONFIRMED`, `REJECTED`, `ROLLBACK`, and `FAILED`.
- **Enforcement**: `Order#confirm`, `Order#rollback`, `Order#reject`, `Order#fail`, `Order#transitionTo`, `Order#isTerminal`.
- **Linked Requirements**: `ORD-FR-001`, `ORD-FR-007`.

### ORD-BR-002: Unique Product Per Order
- **Statement**: An order may not contain duplicate line items with the same `product_code`.
- **Enforcement**: Database constraint `UC_ORDER_ITEMS_PRODUCT_ORDER` on `order_items(product_code, order_id)` created in `01-create_orders_table.xml`.

### ORD-BR-003: Saga Outcome Reconciliation Matrix
- **Statement**: `OrderManageService#getOrderDto` reconciles `payment-orders` and `stock-orders` responses for the same `orderId` and `attemptId`:
  - `ACCEPT` + `ACCEPT` -> `CONFIRMED` (`source = null`), increments `orders_completed` counter.
  - `REJECT` + `REJECT` -> `REJECTED` (`source = orderStock.source()`), increments `orders_failed` counter.
  - `REJECT` + non-`REJECT` (or vice versa) -> `ROLLBACK` (`source = "PAYMENT"` if payment rejected, else `"INVENTORY"`), increments `orders_failed` counter.
- **Enforcement**: `OrderManageService#confirm` updates only orders still in `NEW` status. If `rows == 0` and the persisted order is terminal, returns `null` (no duplicate publication).

### ORD-BR-004: Attempt-Scoped & Tenant-Matched Join
- **Statement**: Incoming records on `payment-orders` and `stock-orders` must have non-null `orderId` and non-null/non-blank `attemptId`. A present tenant header must pass `TenantValidator`. In strict mode, a missing or blank tenant header is rejected. In non-strict mode, a missing or blank header resolves to `app.multitenancy.default-tenant`, or to no tenant when that property is unset. Records are repartitioned by `tenantId:orderId:attemptId` and joined within a 30-second window plus 30-second grace period. Mismatched tenants are dropped with a warning.
- **Enforcement**: `KafkaStreamsConfig#correlateByAttempt`, `TenantExtractingProcessor`, `confirmForMatchingTenant`.

### ORD-BR-005: Transactional Idempotency Key Replay
- **Statement**: When `POST /api/orders` includes a non-blank `Idempotency-Key`, `OrderCreationIdempotency` inserts `(tenant_id, sha256(convert_to(key, 'UTF8')))` into `order_creation_keys` inside the same database transaction as order persistence and outbox publication. A conflicting insert returns the previously stored JSON `OrderResponse`.
- **Enforcement**: `OrderCreationIdempotency#createOrReplay` and `09-order-creation-keys.sql`.

### ORD-BR-006: Strict PostgreSQL Row-Level Security
- **Statement**: In deployments configured with `spring.datasource.username=app_runtime` (such as Kubernetes), runtime database access runs as `app_runtime`. Migration `07` sets `NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE` only when creating the role, so operators must verify those attributes when the role already exists. The checked-in `local` profile configures `spring.datasource.username=appuser` instead; the effective RLS behavior depends on that configured database user's actual PostgreSQL role properties (do not assume `appuser` bypasses RLS solely from its name). `orders`, `order_items`, and `order_creation_keys` enforce `FORCE ROW LEVEL SECURITY` with `tenant_id = NULLIF(current_setting('app.current_tenant', true), '')`. Cross-tenant discovery of retryable `NEW` orders uses the `SECURITY DEFINER` function `find_retryable_new_orders(timestamptz)`.
- **Enforcement**: `06-add-order-tenant-id-and-rls.sql`, `07-harden-order-rls-and-runtime-role.sql`, `09-order-creation-keys.sql`, `TenantDataAutoConfiguration` / `TenantSqlSessionHelper`.

### ORD-BR-007: Soft Deletion Preserves In-Flight Sagas
- **Statement**: `DELETE /api/orders/{id}` marks `deleted = true` and returns `202 Accepted`. `OrderManageService#confirm` uses unfiltered `updateOrderStatusAndSourceById` and `findById` so in-flight saga completions can still finalize soft-deleted orders.

### ORD-BR-008: Similarity Search Threshold Bounds
- **Statement**: When `mode=similarity` and `threshold` is provided on `QUERY /api/orders/search`, `threshold` must be in `[0.0, 1.0]`; otherwise `IllegalArgumentException` (`400 Bad Request`) is thrown. Default threshold when omitted is `0.3`.

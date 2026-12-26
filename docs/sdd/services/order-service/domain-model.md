# Domain Model Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

This document defines the ubiquitous language, entities, value objects, enums, and DTOs owned by `order-service`.

---

## 1. Ubiquitous Language Glossary

| Term | Definition |
| :--- | :--- |
| **Order** | Aggregate root representing a customer purchase request, its delivery address, lifecycle status, line items, and tenant ownership. |
| **OrderItem** | Line item belonging to an `Order`, uniquely keyed per order by `(product_code, order_id)`. |
| **OrderStatus** | Lifecycle state of an order: `NEW`, `ACCEPT`, `REJECTED`, `CONFIRMED`, `FAILED`, `ROLLBACK`. |
| **Outbox Event** | `OrderOutboxEvent` published within the local database transaction and externalized to Kafka (`orders`) by Spring Modulith. |
| **Saga Attempt** | Correlation identifier (`attemptId`) assigned when publishing or retrying an order so `KafkaStreamsConfig` joins only matching payment and inventory responses. |
| **Tenant** | Logical tenant identifier (`tenant_id`) enforced via Hibernate `@TenantId` and PostgreSQL Row-Level Security (`app.current_tenant`). |
| **Soft Delete** | Marks `orders.deleted = true` instead of physically deleting the row so in-flight saga completions can still update status. |

---

## 2. Core Entities and Value Objects

### 2.1 `Order` (Aggregate Root)
- **Source**: `order-service/src/main/java/com/example/orderservice/entities/Order.java`
- **Table**: `orders`
- **Base Class**: `Auditable<String>` (`createdBy`, `createdDate`, `lastModifiedBy`, `lastModifiedDate`)
- **Identity**: `Long id` generated via `@Tsid(TsidFactorySupplier.class)`
- **Key Fields**:
  - `String tenantId` (`@TenantId`, `tenant_id`, non-null, updatable = false, length 64)
  - `Long customerId` (`customer_id`, non-null)
  - `OrderStatus status` (default `OrderStatus.NEW`, persisted as `STRING`)
  - `String source` (length 50; failure source such as `PAYMENT` or `INVENTORY`)
  - `Address deliveryAddress` (`@Embedded` with `delivery_address_*` column overrides)
  - `Short version` (`@Version` optimistic locking)
  - `boolean deleted` (default `false`, non-null)
  - `List<OrderItem> items` (`@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)`)
- **Domain Methods**:
  - `confirm()` — transitions `NEW -> CONFIRMED` and clears `source`.
  - `rollback(String source)` — transitions `NEW -> ROLLBACK` and sets `source`.
  - `reject(String source)` — transitions `NEW -> REJECTED` and sets `source`.
  - `fail(String source)` — transitions `NEW -> FAILED` and sets `source`.
  - `transitionTo(OrderStatus targetStatus, String source)` — dispatches to the four methods above; rejects `NEW`/`ACCEPT`.
  - `isTerminal()` — returns `true` for `CONFIRMED`, `REJECTED`, `ROLLBACK`, or `FAILED`.
  - `getTotalAmount()` — sums `OrderItem#getSubTotal()`.
  - `addOrderItem(OrderItem)` / `removeOrderItem(OrderItem)` — maintains bidirectional association.

### 2.2 `OrderItem` (Entity)
- **Source**: `order-service/src/main/java/com/example/orderservice/entities/OrderItem.java`
- **Table**: `order_items`
- **Unique Constraint**: `UC_ORDER_ITEMS_PRODUCT_ORDER` on `(product_code, order_id)`
- **Identity**: `Long id` generated via `@Tsid(TsidFactorySupplier.class)`
- **Key Fields**:
  - `String tenantId` (`@TenantId`, `tenant_id`, non-null, updatable = false, length 64)
  - `String productCode` (`product_code`, non-null)
  - `int quantity` (non-null)
  - `BigDecimal productPrice` (`NUMERIC(19,2)`)
  - `Order order` (`@ManyToOne(fetch = FetchType.LAZY)`)
- **Domain Method**: `getSubTotal()` returns `productPrice * quantity` (or `BigDecimal.ZERO` if `productPrice == null`).

### 2.3 `OrderStatus` (Enum)
- **Source**: `order-service/src/main/java/com/example/orderservice/entities/OrderStatus.java`
- **Values**: `NEW`, `ACCEPT`, `REJECTED`, `CONFIRMED`, `FAILED`, `ROLLBACK`.

### 2.4 `Address` (Value Object)
- **Source**: `order-service/src/main/java/com/example/orderservice/model/Address.java`
- **Embedded Columns in `orders`**: `delivery_address_line1`, `delivery_address_line2`, `delivery_address_city`, `delivery_address_state`, `delivery_address_zip_code`, `delivery_address_country`.

### 2.5 `OrderOutboxEvent` (Domain Event Wrapper)
- **Source**: `order-service/src/main/java/com/example/orderservice/model/OrderOutboxEvent.java`
- Wraps `OrderDto` and captured `tenantId` for Spring Modulith outbox externalization (`EventExternalizationConfig`).

---

## 3. DTOs

| DTO | Package | Purpose |
| :--- | :--- | :--- |
| `OrderRequest` | `model.request` | Create/update payload (`customerId`, `deliveryAddress`, `items`). |
| `OrderItemRequest` | `model.request` | Requested line item (`productCode`, `quantity`, `productPrice`). |
| `OrderPaginationRequest` | `model.request` | Paging parameters for `GET /api/orders`. |
| `OrderResponse` | `model.response` | REST representation of an order; includes `emptyResponse(Long id)` fallback. |
| `OrderItemResponse` | `model.response` | REST representation of an order line item. |
| `ProductVerificationResult` | `model.response` | Result of verifying product codes via `ProductVerificationPort`. |
| `OrderDto` | `com.example.common.dto` | Cross-service Kafka saga payload carrying `orderId`, `attemptId`, `status`, `source`, items. |

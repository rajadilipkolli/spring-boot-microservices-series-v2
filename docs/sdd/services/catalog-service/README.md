# Catalog Service (`catalog-service`) Specification Overview

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0962f7bce3aaac7e8c6cadbcbb368362a3c4b0acb5fc564e592698257071bd5e -->

- **Service Name**: `catalog-service`
- **Service Prefix**: `CAT`
- **Specification Version**: `1.1.2`
- **Specification Status**: `Approved`
- **Owner / Team**: Commerce Platform Squad
- **Repository Location**: `catalog-service/`
- **API Base Path**: `/catalog-service/api/catalog`

---

<!-- /coderabbit-ai-generated:v1 -->

## 1. Service Mission and Purpose

The **Catalog Service** is the reactive product catalog microservice built with **Spring WebFlux**, **Spring Data R2DBC (PostgreSQL)** with PostgreSQL row-level security (`TenantConnectionFactory`), **Reactive Redis** caching with Redis-backed generation tracking (`ReactiveRedisConfig`, `ProductService`), and a **transactional outbox** (`OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`, `ShedLockConfig`) publishing product events to Kafka (`CatalogKafkaProducerService`).

It enriches product reads with stock availability from `inventory-service` via `InventoryServiceProxy` and `ProductAvailabilityEnricher`, guarded by a Resilience4j circuit breaker (`CircuitBreakerConfig`).

### Key Ownership Boundaries
- **In-Scope / Owned**:
  - Product metadata, pricing, descriptions, codes, and soft-delete lifecycle.
  - Redis read-through caching (with L1 Caffeine first-page cache) and Redis generation-based cache invalidation (`catalog:product:cache:generation` via `ProductService`).
  - Transactional outbox persistence and Kafka event publication (`outbox_events`).
  - Mock product data generation (`POST /catalog-service/api/catalog/generate`).
- **Out-of-Scope / Not Owned**:
  - Stock quantities and reservations (owned by `inventory-service`).
  - Order orchestration and payments (owned by `order-service` and `payment-service`).
  - Edge JWT enforcement and routing (owned by `api-gateway`).

---

## 2. Specification Navigation Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Domain Model](domain-model.md) | Entities & Models | `Product`, `OutboxEvent`, and DTOs. |
| [Functional Requirements](functional-requirements.md) | Requirements (`CAT-FR-001`–`CAT-FR-007`) | CRUD, search, availability enrichment, caching, outbox, and generation. |
| [Business Rules](business-rules.md) | Invariants (`CAT-BR-001`–`CAT-BR-006`) | Soft-delete, idempotent create/restore, RLS tenancy, and outbox owner RLS. |
| [API Contracts](api-contracts.md) | REST Endpoints | Catalog CRUD, search, exists, mock generator, and error handling. |
| [Data Model](data-model.md) | Persistence & Schema | Migrations `01`–`12`, including `09-allow-owner-outbox-rls.sql` and `11-add-product-search-trgm-indexes.sql`. |
| [Workflows](workflows.md) | Workflows | Create/update/delete + outbox, cached read + enrichment, outbox publish/housekeeping. |
| [Integrations](integrations.md) | Downstream & Infra | Kafka producer, `inventory-service` proxy, Redis, PostgreSQL R2DBC, ShedLock. |
| [Architecture](architecture.md) | Structural Architecture | Reactive stack, R2DBC tenancy, caching, and **Outbox & PostgreSQL RLS**. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality Attributes (`CAT-NFR-001`–`CAT-NFR-005`) | Reactive scalability, RLS isolation, resilience, observability, native hints. |
| [Operations](operations.md) | Runtime & Operations | Liquibase migrations, ShedLock jobs, Redis cache invalidation, and diagnostics. |
| [Testing](testing.md) | Testing & Verification | Unit, integration, caching, RLS, contract, and architecture tests. |
| [Traceability Matrix](traceability-matrix.md) | Requirements Traceability | Maps `CAT-FR`, `CAT-BR`, and `CAT-NFR` to source symbols and tests. |
| [Open Questions](open-questions.md) | Open Issues | Follow-up items (`CAT-Q`). |
| [Context Diagram](diagrams/context-diagram.md) | Diagram | Service topology. |
| [Component Diagram](diagrams/component-diagram.md) | Diagram | Internal reactive components. |
| [ER Diagram](diagrams/er-diagram.md) | Diagram | `products` and `outbox_events` tables (plus historical `product_cache_generation`). |
| [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) | Diagram | Outbox event publication and inventory availability enrichment sequence. |
| [State Diagram](diagrams/state-diagram.md) | Diagram | Product soft-delete and outbox event lifecycle states. |

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a247a1a0384cf511fa88cfd4322bab103481ce7dca5fc4da08a48fca9ef99653 -->

## 3. Change Log

### [1.1.2] - 2026-12-31
- Documented the response to an empty bulk existence check.

### [1.1.1] - 2026-12-26
- **Fixed**: Clarified inventory breaker outcomes and repeated product creation requests.

<!-- /coderabbit-ai-generated:v1 -->

### [1.1.0] - 2026-12-26
- Expanded SDD to full service specification matching the `inventory-service` structure.
- Verified migrations `01`–`09` (including `09-allow-owner-outbox-rls.sql`) and all test classes.

### [1.0.0] - 2026-11
- Baseline SDD with architecture, API contracts, and context diagram.

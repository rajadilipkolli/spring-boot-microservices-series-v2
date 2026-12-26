# Order Service (`order-service`) Specification Overview

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1a5fadf32b7ea5716692cf85f95d96137928e94a63e46ad465f7f43eae76e2c7 -->

- **Service Name**: `order-service`
- **Service Prefix**: `ORD`
- **Specification Version**: `1.1.1`
- **Specification Status**: `Approved`
- **Repository Location**: `order-service/`
- **Base Context Path**: `/order-service`
- **API Base Path**: `/order-service/api/orders`
- **Default Port**: `18282` (JobRunr Dashboard: `28282`)

<!-- /coderabbit-ai-generated:v1 -->

## 1. Service Mission
Order orchestration microservice built with **Spring MVC**, **Spring Data JPA (PostgreSQL with RLS; `app_runtime` in deployments that configure it, `appuser` in the checked-in `local` profile)**, **Kafka Streams** (`KafkaStreamsConfig`), **Spring Modulith** event externalization (`EventExternalizationConfig`, `OrderOutboxEvent`), **JobRunr** retry scheduling (`10-create-jobrunr-tables.sql`, `jobrunr.database.skip-create: true`), and transactional idempotent order creation (`OrderCreationIdempotency`). Coordinates order sagas with `inventory-service`, `payment-service`, and `catalog-service`.

## 2. Specification Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Domain Model](domain-model.md) | Domain Entities & DTOs | `Order`, `OrderItem`, `OrderStatus`, `Address`, `OrderOutboxEvent`, and DTOs. |
| [Functional Requirements](functional-requirements.md) | Requirements (`ORD-FR-001`–`ORD-FR-011`) | REST, search, catalog verification, saga join, and retry capabilities. |
| [Business Rules](business-rules.md) | Invariants (`ORD-BR-001`–`ORD-BR-008`) | State transitions, saga reconciliation, RLS, and idempotency rules. |
| [API Contracts](api-contracts.md) | REST Endpoints | All order HTTP routes, pagination/search params, and RFC 9457 error model. |
| [Data Model](data-model.md) | Persistence & Schema | Tables, `find_retryable_new_orders`, RLS policies, and migrations `01`–`10`. |
| [Workflows](workflows.md) | End-to-End Workflows | Order creation, Kafka Streams saga join, and JobRunr retry flows. |
| [Integrations](integrations.md) | Messaging & HTTP | Kafka topics, Modulith outbox, Kafka Streams config, and `catalog-service`. |
| [Architecture](architecture.md) | Structural Architecture | MVC, JPA, RLS/multi-tenancy, search strategies, and JobRunr. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality Attributes (`ORD-NFR-001`–`ORD-NFR-008`) | Virtual threads, pooling, EOS, RLS, Resilience4j, observability, and AOT. |
| [Operations](operations.md) | Runtime & Operations | Ports, Config Server, Liquibase/JobRunr setup, and key metrics. |
| [Testing](testing.md) | Testing & Verification | Unit, integration, RLS, contract, and architecture test inventory. |
| [Traceability Matrix](traceability-matrix.md) | Traceability | Mapping from FR/BR/NFR IDs to source classes and tests. |
| [Open Questions](open-questions.md) | Open Issues (`ORD-Q-001`–`ORD-Q-003`) | Config discrepancies and improvement proposals. |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:80850dd98f668a71d44ef9416a93ddf48337cecbc892e92e442455fd17a3f7ca -->

### Diagrams
- [Context Diagram](diagrams/context-diagram.md) — System and messaging topology.
- [Component Diagram](diagrams/component-diagram.md) — Internal layers and dependencies.
- [ER Diagram](diagrams/er-diagram.md) — Core relational schema.
- [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) — End-to-end order saga flow.
- [State Diagram](diagrams/state-diagram.md) — `Order` lifecycle transitions.

## 3. Change Log

### [1.1.1] - 2026-12-26
- **Fixed**: Corrected the order status default, bulkhead name, and RLS test reference; clarified idempotency and outbox delivery.

<!-- /coderabbit-ai-generated:v1 -->

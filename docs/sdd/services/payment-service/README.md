# Payment Service (`payment-service`) Specification Overview

- **Service Name**: `payment-service`
- **Service Prefix**: `PAY`
- **Specification Version**: `1.2.0`
- **Specification Status**: `Approved`
- **Owner / Team**: Commerce Platform Squad
- **Repository Location**: `payment-service/`
- **Base Context Path**: `/payment-service`
- **API Base Path**: `/payment-service/api/customers`

---

## 1. Service Mission and Purpose

The **Payment Service** manages customer balances, payment reservations, double-entry ledger operations, and saga participation for incoming orders. It provides REST APIs for managing customers and dead-letter topic (DLT) administration, listens for order events from Apache Kafka to execute reservations and settlements, and publishes payment events reliably via a transactional outbox.

The service uses **jOOQ (PostgreSQL) exclusively** for persistence (`DSLContext` + repository interfaces/implementations) with strict row-level security (`PaymentTenantSupport`). Do **not** introduce JPA, Hibernate, `@Entity`, or `JpaRepository` in this service. Distributed messaging is coordinated via the **transactional outbox** (`OutboxPublisher`), **ShedLock** reconciliation (`PaymentReconciler`, `ShedLockConfig`), and Kafka consumers configured with non-blocking retry topics (`.retry` / `.dlt`) and persisted DLT replay (`dlt_records`, `DltRecordService`, `DltAdminController`).

### Key Ownership Boundaries
- **In-Scope / Owned**:
  - Customer accounts and available/reserved balances.
  - Payment operations and ledger entries (`ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, `ReleaseLedgerOperationStrategy`).
  - Transactional outbox event storage and asynchronous Kafka publication (`payment.outbox_events`).
  - Consumer deduplication (`processed_messages`) and DLT record persistence, inspection, replay, and quarantine (`dlt_records`).
- **Out-of-Scope / Not Owned**:
  - Order state orchestration (owned by `order-service`).
  - Inventory stock levels and reservations (owned by `inventory-service`).
  - Product catalog metadata (owned by `catalog-service`).
  - Edge routing and authentication enforcement (handled by `api-gateway`).

---

## 2. Specification Navigation Index

| Document | Topic | Description |
| :--- | :--- | :--- |
| [Domain Model](domain-model.md) | Entities & Strategies | Customer, payment operations, ledger entries, DLT records, and strategies. |
| [Functional Requirements](functional-requirements.md) | Requirements (`PAY-FR-001`–`PAY-FR-007`) | Customer CRUD, order proxy, reserve/capture/release, outbox, and DLT admin. |
| [Business Rules](business-rules.md) | Invariants (`PAY-BR-001`–`PAY-BR-006`) | jOOQ-only rule, tenant selection, RLS + owner outbox RLS, DLT replay rules. |
| [API Contracts](api-contracts.md) | Synchronous REST Endpoints | Customer REST endpoints, `tenantId`-aware `CustomerResponse`, and DLT admin API. |
| [Data Model](data-model.md) | Persistence & Schema | Migrations `00`–`13`, including `12-create_dlt_records_table.sql` and `13-allow-owner-outbox-rls.sql`. |
| [Workflows](workflows.md) | Workflows & Sagas | Reserve/capture/release ledger operations, outbox publishing, and DLT replay. |
| [Integrations](integrations.md) | Messaging & Downstream | Kafka order events, `order-service` proxy, PostgreSQL jOOQ, and ShedLock. |
| [Architecture](architecture.md) | Structural Architecture | jOOQ persistence, ledger strategies, payment engine, and **Outbox & PostgreSQL RLS**. |
| [Non-Functional Requirements](non-functional-requirements.md) | Quality Attributes (`PAY-NFR-001`–`PAY-NFR-005`) | Strict RLS, timeout-guarded provider, idempotency, RBAC, and observability. |
| [Operations](operations.md) | Runtime & Operations | Liquibase migrations, ShedLock reconciliation, DLT admin operations. |
| [Testing](testing.md) | Testing & Verification | Unit, integration, Kafka protocol, DLT, contract, and architecture tests. |
| [Traceability Matrix](traceability-matrix.md) | Requirements Traceability | Maps `PAY-FR`, `PAY-BR`, and `PAY-NFR` to source symbols and tests. |
| [Open Questions](open-questions.md) | Open Issues | Open questions and follow-ups (`PAY-Q`). |
| [Context Diagram](diagrams/context-diagram.md) | Diagrams | Payment saga and reconciliation topology. |
| [Component Diagram](diagrams/component-diagram.md) | Diagram | Internal jOOQ, payment engine, outbox, and DLT components. |
| [ER Diagram](diagrams/er-diagram.md) | Diagram | `payment` schema tables. |
| [Saga Sequence Diagram](diagrams/saga-sequence-diagram.md) | Diagram | Reserve / capture / release saga and outbox flow. |
| [State Diagram](diagrams/state-diagram.md) | Diagram | Payment operation and DLT record lifecycle states. |

---

## 3. Change Log

### [1.2.0] - 2026-12-26
- Expanded SDD to full service specification matching the `inventory-service` structure.
- Verified migrations `00`–`13` (including `13-allow-owner-outbox-rls.sql`) and all test classes.

### [1.1.0] - 2026-12-25
- Added jOOQ-only persistence constraint to prevent accidental JPA/Hibernate usage.
- Documented DLT record persistence (`12-create_dlt_records_table.sql`), `DltRecordService` (`DltReprocessor`), and admin API (`/api/admin/dlt/records`).

### [1.0.0] - 2026-11
- Baseline Release: Initial `payment-service` specification covering jOOQ persistence, RLS (`PaymentTenantSupport`), transactional outbox, ShedLock reconciliation, and ledger strategies.

# Payment Service (`payment-service`) Specification Overview

- **Service Name**: `payment-service`
- **Service Prefix**: `PAY`
- **Specification Version**: `1.1.0`
- **Specification Status**: `Draft`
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
  - Transactional outbox event storage and asynchronous Kafka publication (`outbox_events`).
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
| [Architecture](architecture.md) | Structural Architecture | jOOQ persistence, ledger strategies, payment engine, and Kafka listeners. |
| [API Contracts](api-contracts.md) | Synchronous REST Endpoints | Customer REST endpoints, `tenantId`-aware `CustomerResponse`, and DLT admin endpoints (`/api/admin/dlt/records`). |
| [Context Diagram](diagrams/context-diagram.md) | Diagrams | Payment saga and reconciliation topology. |

---

## 3. Change Log

### [1.1.0] - 2026-12-25
- Added jOOQ-only persistence constraint to prevent accidental JPA/Hibernate usage.
- Documented DLT record persistence (`12-create_dlt_records_table.sql`), `DltRecordService` (`DltReprocessor`), and admin API (`/api/admin/dlt/records`).

### [1.0.0] - 2026-11
- **Baseline Release**: Initial `payment-service` specification covering jOOQ persistence, RLS (`PaymentTenantSupport`), transactional outbox, ShedLock reconciliation, and ledger strategies.

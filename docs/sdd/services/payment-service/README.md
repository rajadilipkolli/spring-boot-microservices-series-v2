# Payment Service (`payment-service`) Specification Overview

- **Service Name**: `payment-service`
- **Service Prefix**: `PAY`
- **Specification Version**: `1.0.0`
- **Specification Status**: `Draft`
- **Repository Location**: `payment-service/`
- **API Base Path**: `/payment-service/api/customers`

## 1. Service Mission
Customer balance, payment reservation, ledger, and saga-participant microservice built with **Spring MVC**, **jOOQ (PostgreSQL)** with strict row-level security (`PaymentTenantSupport`), **transactional outbox** (`OutboxPublisher`), **ShedLock** reconciliation (`PaymentReconciler`, `ShedLockConfig`), and strategy-based ledger operations (`ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, `ReleaseLedgerOperationStrategy`).

## 2. Specification Index
- [Architecture](architecture.md) — jOOQ persistence, ledger strategies, payment engine, and Kafka listeners.
- [API Contracts](api-contracts.md) — Customer REST endpoints and `tenantId`-aware `CustomerResponse`.
- [Context Diagram](diagrams/context-diagram.md) — Payment saga and reconciliation topology.

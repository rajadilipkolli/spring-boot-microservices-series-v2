# Non-Functional Requirements: Payment Service

- **PAY-NFR-001 (Persistence Constraint)**: Application repositories are jOOQ-only (`DSLContext`); no JPA/Hibernate. ShedLock may persist scheduler locks via `JdbcTemplateLockProvider`.
- **PAY-NFR-002 (Multi-Tenant Isolation)**: PostgreSQL RLS is enforced on `customers`, `payment_operations`, `ledger_entries`, and `outbox_events` (excluding `payment.shedlock`) for `app_runtime` (`NOSUPERUSER NOBYPASSRLS`). `NO FORCE ROW LEVEL SECURITY` on `payment.outbox_events` (`13-allow-owner-outbox-rls.sql`) exempts the table owner from RLS on direct queries as well as within `SECURITY DEFINER` functions, while `SECURITY DEFINER` outbox functions remain the intended cross-tenant access path for `app_runtime`.
- **PAY-NFR-003 (Fault Tolerance & Timeout Safety)**: `TimeoutGuardedPaymentProvider` wraps `InternalLedgerAdapter`; `GlobalExceptionHandler` maps `CallNotPermittedException` and `HttpServerErrorException` to `503 ProblemDetail`.
- **PAY-NFR-004 (Idempotency & Reliability)**: Operation-key / downstream-key idempotency (`PaymentOperationEngine`, `InternalLedgerAdapter`), durable `payment_operations`, transactional outbox, and Kafka `.retry`/`.dlt` + persisted `dlt_records`.
- **PAY-NFR-005 (Security)**: `/api/admin/dlt/records` requires `ADMIN` client role (`retailstore-webapp`) and denies access without JWT configuration.

# Non-Functional Requirements: Payment Service

- **PAY-NFR-001 (Persistence Constraint)**: jOOQ-only (`DSLContext`); no JPA/Hibernate.
- **PAY-NFR-002 (Multi-Tenant Isolation)**: PostgreSQL RLS enforced on `payment` tables for `app_runtime` (`NOSUPERUSER NOBYPASSRLS`), with `NO FORCE ROW LEVEL SECURITY` on `payment.outbox_events` (`13-allow-owner-outbox-rls.sql`) for owner `SECURITY DEFINER` outbox functions only.
- **PAY-NFR-003 (Fault Tolerance & Timeout Safety)**: `TimeoutGuardedPaymentProvider` wraps `InternalLedgerAdapter`; `GlobalExceptionHandler` maps `CallNotPermittedException` and `HttpServerErrorException` to `503 ProblemDetail`.
- **PAY-NFR-004 (Idempotency & Reliability)**: `processed_messages` deduplication, durable `payment_operations`, transactional outbox, and Kafka `.retry`/`.dlt` + persisted `dlt_records`.
- **PAY-NFR-005 (Security)**: `/api/admin/dlt/records` requires `ADMIN` client role (`retailstore-webapp`) and denies access without JWT configuration.

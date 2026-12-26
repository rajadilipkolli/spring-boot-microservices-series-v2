# Workflows: Payment Service

## 1. Order Payment Saga (Reserve / Capture / Release)
1. `KafkaListenerConfig` validates and dispatches an order event to `PaymentOrderManageService` (without consulting `processed_messages`). Duplicate protection is handled via operation keys in `PaymentOperationEngine` and downstream keys in `InternalLedgerAdapter`.
2. `PaymentOrderManageService` delegates to `PaymentOperationEngine` and the matching strategy (`ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, or `ReleaseLedgerOperationStrategy`).
3. `TimeoutGuardedPaymentProvider` invokes `InternalLedgerAdapter`, which updates `customers` balances and inserts into `ledger_entries` in a separate `REQUIRES_NEW` transaction. `PaymentOperationEngine` then completes `payment_operations` in a later transaction; only `RESERVE` updates a `payment.outbox_events` reply (`CAPTURE` and `RELEASE` `executeSettlementCompletion` calls complete the operation without updating an outbox reply). If completion fails after the adapter commits, ledger and balance changes may already be committed; `PaymentReconciler` handles reconciliation across this boundary.
4. `OutboxPublisher` (under ShedLock) claims pending rows via `SECURITY DEFINER` outbox functions (`13-allow-owner-outbox-rls.sql`) and publishes payment events to Kafka.

## 2. DLT Inspection, Replay, and Quarantine
1. Messages exhausting `.retry` attempts—or failing with non-retryable `CustomerNotFoundException`, `OperationConflictException`, or `IllegalArgumentException` without exhausting retries—are persisted to `payment.dlt_records` with status `PENDING`.
2. An `ADMIN` inspects records via `GET /api/admin/dlt/records` or `GET /{id}`.
3. `POST /{id}/replay` republishes to the original topic with the stored tenant and marks `REPLAYED` only after Kafka acknowledges publication.
4. `POST /{id}/quarantine` marks unrecoverable records `QUARANTINED`.

# Workflows: Payment Service

## 1. Order Payment Saga (Reserve / Capture / Release)
1. `KafkaListenerConfig` receives an order event and checks `processed_messages` for deduplication.
2. `PaymentOrderManageService` delegates to `PaymentOperationEngine` and the matching strategy (`ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, or `ReleaseLedgerOperationStrategy`).
3. `TimeoutGuardedPaymentProvider` invokes `InternalLedgerAdapter`, updating `customers` balances, `payment_operations`, `ledger_entries`, and inserting into `payment.outbox_events` in one transaction.
4. `OutboxPublisher` (under ShedLock) claims pending rows via `SECURITY DEFINER` outbox functions (`13-allow-owner-outbox-rls.sql`) and publishes payment events to Kafka.

## 2. DLT Inspection, Replay, and Quarantine
1. Messages exhausting `.retry` attempts are persisted to `payment.dlt_records` with status `PENDING`.
2. An `ADMIN` inspects records via `GET /api/admin/dlt/records` or `GET /{id}`.
3. `POST /{id}/replay` republishes to the original topic with the stored tenant and marks `REPLAYED` only after Kafka acknowledges publication.
4. `POST /{id}/quarantine` marks unrecoverable records `QUARANTINED`.

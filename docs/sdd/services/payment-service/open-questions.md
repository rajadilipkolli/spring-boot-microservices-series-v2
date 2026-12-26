# Open Questions: Payment Service

- **PAY-Q-001 (DLT Replay Timeout Uncertainty)**: As noted in `api-contracts.md`, a replay timeout leaves the record retryable even though Kafka delivery may be uncertain. Confirm whether downstream consumers should guarantee idempotency for all replayed records (the order-processing path uses operation keys in `PaymentOperationEngine` and downstream keys in `InternalLedgerAdapter`, rather than `processed_messages`).
- **PAY-Q-002 (Missing-Tenant DLT Records)**: Confirm operational runbook steps for `dlt_records` without a stored `tenant_id`.

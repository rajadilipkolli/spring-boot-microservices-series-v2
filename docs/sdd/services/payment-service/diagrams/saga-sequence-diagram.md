# Saga Sequence Diagram: Payment Service

```mermaid
sequenceDiagram
    participant Kafka
    participant Pay as PaymentOrderManageService
    participant Engine as PaymentOperationEngine
    participant Ledger as InternalLedgerAdapter
    participant DB as PostgreSQL (payment schema, jOOQ + RLS)
    participant Pub as OutboxPublisher (ShedLock)

    Kafka->>Pay: Order event (reserve / capture / release)
    Pay->>Engine: Execute ledger strategy (operation-key deduplication)
    Engine->>Ledger: Execute provider command (downstream-key deduplication)
    Ledger->>DB: Update customers + insert ledger_entries (REQUIRES_NEW tx)
    Ledger-->>Engine: Return provider result (committed)
    Engine->>DB: Complete payment_operations + update outbox_events replies (later tx)
    Note over Engine,DB: If completion fails, ledger/balance changes may already be committed; PaymentReconciler handles reconciliation.
    Pub->>DB: Claim pending outbox_events (SECURITY DEFINER, owner bypass via 13-allow-owner-outbox-rls.sql)
    Pub->>Kafka: Publish payment event
    Pub->>DB: Mark outbox_events published
```

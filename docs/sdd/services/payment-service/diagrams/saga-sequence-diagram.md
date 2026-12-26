# Saga Sequence Diagram: Payment Service

```mermaid
sequenceDiagram
    participant Kafka
    participant Pay as PaymentOrderManageService
    participant Engine as PaymentOperationEngine
    participant DB as PostgreSQL (payment schema, jOOQ + RLS)
    participant Pub as OutboxPublisher (ShedLock)

    Kafka->>Pay: Order event (reserve / capture / release)
    Pay->>DB: Check processed_messages
    Pay->>Engine: Execute ledger strategy
    Engine->>DB: Update customers + payment_operations + ledger_entries + outbox_events (same tx)
    Pub->>DB: Claim pending outbox_events (SECURITY DEFINER, owner bypass via 13-allow-owner-outbox-rls.sql)
    Pub->>Kafka: Publish payment event
    Pub->>DB: Mark outbox_events published
```

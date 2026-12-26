# Saga / Outbox Sequence Diagram: Catalog Service

```mermaid
sequenceDiagram
    participant Client
    participant Cat as ProductController
    participant DB as PostgreSQL (R2DBC + RLS)
    participant Pub as OutboxPublisherService (ShedLock)
    participant Kafka

    Client->>Cat: POST /catalog-service/api/catalog
    Cat->>DB: Insert Product + OutboxEvent (same tx)
    Cat-->>Client: 201 Created
    Pub->>DB: Claim pending outbox_events (SECURITY DEFINER, owner bypass via 09-allow-owner-outbox-rls.sql)
    Pub->>Kafka: Publish product event (CatalogKafkaProducerService)
    Pub->>DB: Mark outbox_events published
```

# Saga / Outbox Sequence Diagram: Catalog Service

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2f91647673d0fdd5ded9e2f1de81a6dc2bd10baeadd0912b9531ce1d16aecd80 -->

```mermaid
sequenceDiagram
    participant Client
    participant Cat as ProductController
    participant DB as PostgreSQL (R2DBC + RLS)
    participant Pub as OutboxPublisherService (ShedLock)
    participant Kafka

    Client->>Cat: POST /catalog-service/api/catalog
    Cat->>DB: Look up active product by code (case insensitive)
    alt Active product exists
        Cat-->>Client: 201 Created with existing product
        Note over Cat,DB: No product row saved or outbox event created
    else Create or restore product
        Cat->>DB: Save product and OutboxEvent in one transaction
        Cat-->>Client: 201 Created
        Pub->>DB: Claim pending outbox_events (SECURITY DEFINER, owner bypass via 09-allow-owner-outbox-rls.sql)
        Pub->>Kafka: Publish product event (CatalogKafkaProducerService)
        Pub->>DB: Mark outbox_events published
    end
```

<!-- /coderabbit-ai-generated:v1 -->

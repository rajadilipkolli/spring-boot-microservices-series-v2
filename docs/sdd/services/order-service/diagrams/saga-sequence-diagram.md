# Saga Sequence Diagram: Order Service

```mermaid
sequenceDiagram
    participant C as Client / api-gateway
    participant O as order-service
    participant Cat as catalog-service
    participant DB as PostgreSQL (RLS)
    participant K as Kafka
    participant Pay as payment-service
    participant Inv as inventory-service

    C->>O: POST /order-service/api/orders (optional Idempotency-Key)
    O->>DB: Claim key in order_creation_keys (if nonblank)
    alt Idempotency-Key already exists
        DB-->>O: Stored OrderResponse
        O-->>C: Return stored OrderResponse (no catalog call or insert)
    else New key or no key
        O->>Cat: Verify product codes (Resilience4j CB)
        Cat-->>O: ProductVerificationResult
        O->>DB: Insert orders (NEW) + event_publication (OrderOutboxEvent)
        O-->>C: 201 Created (OrderResponse)
    end

    DB-->>K: Modulith outbox publishes to topic "orders" (with tenant header)
    K->>Pay: Consume "orders"
    K->>Inv: Consume "orders"
    Pay-->>K: Emit outcome to "payment-orders"
    Inv-->>K: Emit outcome to "stock-orders"

    K->>O: KafkaStreamsConfig joins by tenantId:orderId:attemptId (30s window + 30s grace)
    O->>DB: OrderManageService#confirm updates NEW -> CONFIRMED / REJECTED / ROLLBACK
    O->>K: Publish final outcome to "orders" (tenant header restored)
```

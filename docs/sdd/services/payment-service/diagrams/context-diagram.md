# Context Diagram: Payment Service

```mermaid
flowchart LR
    GW["api-gateway"] --> Pay["payment-service"]
    Pay --> PG["PostgreSQL (jOOQ + RLS + Outbox)"]
    Kafka -->|"orders (reserve/confirm)"| Pay
    Pay -->|"payment-orders (outbox)"| Kafka["Kafka"]
    Pay --> Ord["order-service"]
```

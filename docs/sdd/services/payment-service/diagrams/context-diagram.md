# Context Diagram: Payment Service

```mermaid
flowchart LR
    GW["api-gateway"] --> Pay["payment-service"]
    Pay --> PG["PostgreSQL (jOOQ + RLS + Outbox)"]
    Pay --> Kafka["Kafka"]
    Pay --> Ord["order-service"]
```

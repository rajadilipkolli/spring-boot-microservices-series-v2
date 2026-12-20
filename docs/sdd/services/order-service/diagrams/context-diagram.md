# Context Diagram: Order Service

```mermaid
flowchart LR
    GW["api-gateway"] --> Ord["order-service"]
    Ord --> PG["PostgreSQL (JPA + Outbox)"]
    Ord --> Cat["catalog-service"]
    Ord --> Kafka["Kafka / Kafka Streams"]
    Kafka --> Inv["inventory-service"]
    Kafka --> Pay["payment-service"]
```

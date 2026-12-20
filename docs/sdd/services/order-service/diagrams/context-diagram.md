# Context Diagram: Order Service

```mermaid
flowchart LR
    GW["api-gateway"] --> Ord["order-service"]
    Ord --> PG["PostgreSQL (JPA + Outbox)"]
    Ord --> Cat["catalog-service"]
    Ord -->|"orders"| Kafka["Kafka / Kafka Streams"]
    Kafka -->|"orders"| Inv["inventory-service"]
    Kafka -->|"orders"| Pay["payment-service"]
    Inv -->|"stock-orders"| Kafka
    Pay -->|"payment-orders"| Kafka
    Kafka -->|"joined responses / orders"| Ord
```

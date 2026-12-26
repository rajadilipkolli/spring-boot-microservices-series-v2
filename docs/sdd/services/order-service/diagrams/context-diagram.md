# Context Diagram: Order Service

```mermaid
flowchart LR
    GW["api-gateway"] -->|"HTTP /order-service/api/orders"| Ord["order-service"]
    Ord -->|"JPA + Outbox + JobRunr (RLS / app_runtime)"| PG["PostgreSQL"]
    Ord -->|"HTTP (Resilience4j CB)"| Cat["catalog-service"]
    Ord -->|"orders (outbox + joined result)"| Kafka["Kafka / Kafka Streams"]
    Kafka -->|"orders"| Inv["inventory-service"]
    Kafka -->|"orders"| Pay["payment-service"]
    Inv -->|"stock-orders"| Kafka
    Pay -->|"payment-orders"| Kafka
    Kafka -->|"payment-orders / stock-orders"| Ord
    Ord -->|"deserialization errors"| DLQ["recovererDLQ"]
```

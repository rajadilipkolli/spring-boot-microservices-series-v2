# Context Diagram: Catalog Service

```mermaid
flowchart LR
    GW["api-gateway"] --> Cat["catalog-service"]
    Cat --> PG["PostgreSQL (R2DBC + RLS)"]
    Cat --> Redis["Redis (Reactive Cache)"]
    Cat --> Kafka["Kafka (Outbox Events)"]
    Cat --> Inv["inventory-service"]
```

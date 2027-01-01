# Component Diagram: Catalog Service

```mermaid
flowchart LR
    GW["api-gateway"] --> PC["ProductController"]
    GW --> GenC["ProductMockGeneratorController"]
    PC --> PS["ProductService"]
    PS --> Enrich["ProductAvailabilityEnricher"]
    Enrich --> InvProxy["InventoryServiceProxy (CircuitBreaker)"]
    InvProxy --> Inv["inventory-service"]
    PS --> Repo["ProductRepository (R2DBC)"]
    PS --> Redis["ReactiveRedisConfig / ReactiveStringRedisTemplate + Caffeine"]
    PS --> Outbox["OutboxService / OutboxEventRepositoryImpl"]
    Repo --> Tenant["TenantConnectionFactory (PostgreSQL RLS)"]
    Outbox --> Tenant
    Pub["OutboxPublisherService (ShedLock)"] --> Outbox
    Pub --> Kafka["CatalogKafkaProducerService / Kafka"]
    HK["OutboxHousekeepingService (ShedLock)"] --> Outbox
```

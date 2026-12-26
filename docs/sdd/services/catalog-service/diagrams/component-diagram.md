# Component Diagram: Catalog Service

```mermaid
flowchart LR
    GW["api-gateway"] --> PC["ProductController"]
    GW --> GenC["ProductMockGeneratorController"]
    PC --> Enrich["ProductAvailabilityEnricher"]
    Enrich --> InvProxy["InventoryServiceProxy (CircuitBreaker)"]
    InvProxy --> Inv["inventory-service"]
    PC --> Repo["ProductRepository (R2DBC)"]
    PC --> Redis["ReactiveRedisConfig / ProductCacheGenerationRepository"]
    PC --> Outbox["OutboxService / OutboxEventRepositoryImpl"]
    Repo --> Tenant["TenantConnectionFactory (PostgreSQL RLS)"]
    Outbox --> Tenant
    Pub["OutboxPublisherService (ShedLock)"] --> Outbox
    Pub --> Kafka["CatalogKafkaProducerService / Kafka"]
    HK["OutboxHousekeepingService (ShedLock)"] --> Outbox
```

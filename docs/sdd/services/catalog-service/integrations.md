# Integrations: Catalog Service

| Target | Protocol | Purpose | Key Classes |
| :--- | :--- | :--- | :--- |
| PostgreSQL | R2DBC | Reactive persistence for `products`, `outbox_events`, and `product_cache_generation` with RLS. | `TenantConnectionFactory`, `ProductRepository`, `OutboxEventRepositoryImpl` |
| Redis | Reactive Redis | Read-through caching and cache generation tracking. | `ReactiveRedisConfig`, `ProductCacheGenerationRepository` |
| Apache Kafka | Kafka Producer | Publishes product events via transactional outbox. | `CatalogKafkaProducerService`, `OutboxPublisherService` |
| `inventory-service` | HTTP (WebClient + Circuit Breaker) | Fetches stock availability for product enrichment. | `InventoryServiceProxy`, `ProductAvailabilityEnricher`, `CircuitBreakerConfig` |
| ShedLock | PostgreSQL | Coordinates scheduled outbox publishing and housekeeping across replicas. | `ShedLockConfig`, `OutboxHousekeepingService` |

# Integrations: Catalog Service

| Target | Protocol | Purpose | Key Classes |
| :--- | :--- | :--- | :--- |
| PostgreSQL | R2DBC | Reactive persistence for `products`, `outbox_events`, and `product_cache_generation` (cache generation tracking) with RLS. | `TenantConnectionFactory`, `ProductRepository`, `ProductCacheGenerationRepository`, `OutboxEventRepositoryImpl` |
| Redis | Reactive Redis | Read-through caching for product responses. | `ReactiveRedisConfig` |
| Apache Kafka | Kafka Producer | Publishes product events via transactional outbox. | `CatalogKafkaProducerService`, `OutboxPublisherService` |
| `inventory-service` | HTTP (WebClient + Circuit Breaker) | Fetches stock availability for product enrichment. | `InventoryServiceProxy`, `ProductAvailabilityEnricher`, `CircuitBreakerConfig` |
| ShedLock | PostgreSQL | Coordinates scheduled outbox publishing and housekeeping across replicas. | `ShedLockConfig`, `OutboxHousekeepingService` |

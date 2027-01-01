# Integrations: Catalog Service

| Target | Protocol | Purpose | Key Classes |
| :--- | :--- | :--- | :--- |
| PostgreSQL | R2DBC | Reactive persistence for `products` and `outbox_events` with RLS. | `TenantConnectionFactory`, `ProductRepository`, `OutboxEventRepositoryImpl` |
| Redis | Reactive Redis | Read-through caching for product responses, atomic `INCR` cache generation tracking (`catalog:product:cache:generation`, seeded via `Instant.now().toEpochMilli()` when missing, with `:pending` guard), and availability projection hashes (`catalog:availability:v2:{tenantId}`). | `ReactiveRedisConfig`, `ReactiveStringRedisTemplate`, `ProductService`, `InventoryAvailabilityConsumer` |
| Apache Kafka | Kafka Producer | Publishes product events via transactional outbox. | `CatalogKafkaProducerService`, `OutboxPublisherService` |
| `inventory-service` | HTTP (WebClient + Circuit Breaker) | Fetches stock availability for product enrichment. | `InventoryServiceProxy`, `ProductAvailabilityEnricher`, `CircuitBreakerConfig` |
| ShedLock | PostgreSQL | Coordinates scheduled outbox publishing and housekeeping across replicas. | `ShedLockConfig`, `OutboxHousekeepingService` |

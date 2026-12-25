# Catalog Service (`catalog-service`) Specification Overview

- **Service Name**: `catalog-service`
- **Service Prefix**: `CAT`
- **Specification Version**: `1.0.0`
- **Specification Status**: `Draft`
- **Repository Location**: `catalog-service/`
- **API Base Path**: `/catalog-service/api/catalog`

## 1. Service Mission
Reactive product catalog microservice built with **Spring WebFlux**, **R2DBC (PostgreSQL)** with row-level security (`TenantConnectionFactory`), **Reactive Redis** caching (`ReactiveRedisConfig`, `ProductCacheGeneration`), and a **transactional outbox** (`OutboxPublisherService`, `OutboxHousekeepingService`, `ShedLockConfig`) publishing product events to Kafka (`CatalogKafkaProducerService`).

## 2. Specification Index
- [Architecture](architecture.md) — Reactive stack, R2DBC tenancy, caching, and outbox.
- [API Contracts](api-contracts.md) — Catalog CRUD and mock generator endpoints.
- [Context Diagram](diagrams/context-diagram.md) — Service topology.

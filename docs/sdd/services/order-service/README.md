# Order Service (`order-service`) Specification Overview

- **Service Name**: `order-service`
- **Service Prefix**: `ORD`
- **Specification Version**: `1.0.0`
- **Specification Status**: `Draft`
- **Repository Location**: `order-service/`
- **API Base Path**: `/order-service/api/orders`

## 1. Service Mission
Order orchestration microservice built with **Spring MVC**, **Spring Data JPA (PostgreSQL)**, **Kafka Streams** (`KafkaStreamsConfig`), **Spring Modulith** event externalization (`EventExternalizationConfig`, `OrderOutboxEvent`), and idempotent order creation (`OrderCreationIdempotency`). Coordinates order sagas with `inventory-service`, `payment-service`, and `catalog-service`.

## 2. Specification Index
- [Architecture](architecture.md) — MVC, JPA, Kafka Streams, search strategies, and retry scheduling.
- [API Contracts](api-contracts.md) — Order REST endpoints and search/pagination DTOs.
- [Context Diagram](diagrams/context-diagram.md) — Saga and messaging topology.

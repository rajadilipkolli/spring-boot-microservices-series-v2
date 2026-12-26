# Integrations: Payment Service

| Target | Protocol | Purpose | Key Classes |
| :--- | :--- | :--- | :--- |
| PostgreSQL (`payment` schema) | JDBC / jOOQ | Exclusive persistence layer with RLS (`PaymentTenantSupport`). | `JooqConfig`, `TsidRecordListener`, `CustomerRepositoryImpl`, `LedgerRepositoryImpl`, `OutboxEventRepositoryImpl` |
| Apache Kafka | Kafka Consumer & Producer | Consumes order events (`.retry` / `.dlt`) and publishes payment events via outbox / DLT replay. | `KafkaListenerConfig`, `PaymentOrderManageService`, `OutboxPublisher`, `DltRecordService` |
| `order-service` | HTTP Client | Fetches customer orders for `GET /{id}/orders`. | `OrderProxyService`, `OrderServiceProxy`, `HttpClientConfig` |
| ShedLock | PostgreSQL | Coordinates `OutboxPublisher` and `PaymentReconciler` across replicas. | `ShedLockConfig`, `PaymentReconciler` |
| Keycloak | JWT OAuth2 Resource Server | Secures `/api/admin/dlt/records` (`retailstore-webapp` `ADMIN` role) and resolves `tenant_id`. | Spring Security resource server config |

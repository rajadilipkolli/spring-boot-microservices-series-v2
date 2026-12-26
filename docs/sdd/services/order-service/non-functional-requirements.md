# Non-Functional Requirements: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:102b49ff41f6ef083fed2540020e6f25a1e17845885beb8b4a096ef263df11e8 -->

| ID | Category | Requirement | Evidence / Configuration |
| :--- | :--- | :--- | :--- |
| `ORD-NFR-001` | Concurrency & Throughput | Java virtual threads enabled for MVC and I/O workloads. | `spring.threads.virtual.enabled: true` |
| `ORD-NFR-002` | Database Pooling | HikariCP pool configured for batched PostgreSQL writes and TCP keepalive. | `maximum-pool-size: 30`, `minimum-idle: 10`, `reWriteBatchedInserts: true`, `socketTimeout: 30`, `tcpKeepAlive: true` |
| `ORD-NFR-003` | Query Performance | Hibernate batch fetching and slow query logging. | `default_batch_fetch_size: 25`, `LOG_QUERIES_SLOWER_THAN_MS: 250`, `jdbc.time_zone: UTC` |
| `ORD-NFR-004` | Messaging Consistency | Exactly-once Kafka Streams processing and transactional outbox. | `processing.guarantee: exactly_once_v2`, `producer.acks: all`, `spring.modulith.events.externalization.mode: outbox` |
| `ORD-NFR-005` | Multi-Tenant Isolation | Strict PostgreSQL RLS enforced under non-bypass `app_runtime` role. | `app.multitenancy.rls-enabled: true`, migrations `06`, `07`, `09`, `OrderRepositoryTest#similaritySearchAndRlsIsolateTenantsUnderAppRuntime` |
| `ORD-NFR-006` | Fault Tolerance | Resilience4j circuit breaker, rate limiter, and bulkhead on `GET /api/orders/{id}`; circuit breaker on `catalog-service` calls. | `OrderController#getOrderById`, `CatalogService#productsExistsByCodes` |
| `ORD-NFR-007` | Observability | Micrometer `@Observed` spans, saga counters (`orders_completed`, `orders_failed`), JobRunr metrics, and Kafka Streams `INFO` metrics. | `ObservedAspectConfiguration`, `OrderManageService`, `jobrunr.background-job-server.metrics.enabled: true` |
| `ORD-NFR-008` | Native Image / AOT | GraalVM reachability and serialization metadata maintained. | `OrderServiceRuntimeHints`, `META-INF/native-image/.../reachability-metadata.json` |

<!-- /coderabbit-ai-generated:v1 -->

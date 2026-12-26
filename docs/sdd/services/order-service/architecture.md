# Architecture: Order Service

- **Entry Point**: `OrderServiceApplication` (with `OrderServiceRuntimeHints` for GraalVM AOT).
- **Persistence & Multi-Tenancy**: Spring Data JPA (`Order`, `OrderItem`, `OrderRepository`, `OrderItemRepository`, `AuditConfiguration`, `Auditable`), `OrderCreationIdempotency` (`order_creation_keys`), Spring Modulith outbox (`event_publication`, `event_publication_archive`), and PostgreSQL Row-Level Security (`app_runtime` role in deployments that configure it, `appuser` in the checked-in `local` profile; migrations `06`, `07`, `09`) integrated with `TenantDataAutoConfiguration` and `TenantSqlSessionHelper`.
- **Search Strategies**: `OrderSearchRepository` with `KeywordOrderSearchStrategy` and `SimilarityOrderSearchStrategy` (backed by `pg_trgm` GIN indexes from `04-add-pg-trgm-search.xml`).
- **Saga & Messaging**: `OrderManageService`, `KafkaConfig`, `KafkaStreamsConfig` (attempt- and tenant-scoped windowed join with `exactly_once_v2` and `RecoveringDeserializationExceptionHandler` -> `recovererDLQ`), and `EventExternalizationConfig` (`OrderOutboxEvent`).
- **Background Retry Scheduling**: JobRunr (`10-create-jobrunr-tables.sql`, `jobrunr.database.skip-create: true`, dashboard on port `28282`), `OrderRetryScheduler` (`*/1 * * * *`), and `OrderRetryService` (using `SECURITY DEFINER` function `find_retryable_new_orders`).
- **Catalog Verification**: `ProductVerificationPort` implemented by `CatalogService` (Resilience4j `@CircuitBreaker(name = "catalog-service")`) and `CatalogServiceProxy` via `HttpClientConfig`.
- **Controllers & Mapping**: `OrderController` (`OrderApi`), `OrderMapper`, `OrderMapperDecorator`, `GlobalExceptionHandler` (RFC 9457 `ProblemDetail`).

See [Component Diagram](diagrams/component-diagram.md) and [Data Model](data-model.md) for details.

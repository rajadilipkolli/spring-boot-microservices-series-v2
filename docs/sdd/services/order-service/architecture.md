# Architecture: Order Service

- **Entry Point**: `OrderServiceApplication` (with `OrderServiceRuntimeHints`).
- **Persistence**: Spring Data JPA (`Order`, `OrderItem`, `OrderRepository`, `OrderItemRepository`, `OrderOutboxEvent`, `OrderCreationIdempotency`, `AuditConfiguration`, `Auditable`).
- **Search Strategies**: `OrderSearchRepository` with `KeywordOrderSearchStrategy` and `SimilarityOrderSearchStrategy`.
- **Saga & Messaging**: `OrderManageService`, `KafkaConfig`, `KafkaStreamsConfig`, `EventExternalizationConfig`, `OrderRetryScheduler`, `OrderRetryService`.
- **Catalog Verification**: `ProductVerificationPort` implemented by `CatalogService` / `CatalogServiceProxy` via `HttpClientConfig`.
- **Controllers & Mapping**: `OrderController` (`OrderApi`), `OrderMapper`, `OrderMapperDecorator`, `GlobalExceptionHandler`.

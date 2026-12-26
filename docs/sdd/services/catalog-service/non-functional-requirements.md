# Non-Functional Requirements: Catalog Service

- **CAT-NFR-001 (Reactive Architecture)**: Non-blocking WebFlux + R2DBC + Reactive Redis stack end-to-end.
- **CAT-NFR-002 (Multi-Tenant Isolation)**: PostgreSQL RLS enforced on `products` and `outbox_events` for `app_runtime` (`NOSUPERUSER NOBYPASSRLS`), with `NO FORCE ROW LEVEL SECURITY` on `outbox_events` (`09-allow-owner-outbox-rls.sql`) for owner `SECURITY DEFINER` outbox functions only.
- **CAT-NFR-003 (Resilience)**: Resilience4j circuit breaker (`CircuitBreakerConfig`) protects `InventoryServiceProxy` calls, returning `503` via `CustomResponseStatusException` when open.
- **CAT-NFR-004 (Native Image Hints)**: Runtime hints registered via `CatalogServiceRuntimeHints`.
- **CAT-NFR-005 (Consistency & Reliability)**: Transactional outbox (`OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`) coordinated by ShedLock (`ShedLockConfig`).

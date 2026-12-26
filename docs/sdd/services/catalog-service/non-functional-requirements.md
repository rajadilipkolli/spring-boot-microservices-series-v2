# Non-Functional Requirements: Catalog Service

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f513ad929d0889d4208e6f0dcc3f5165a5d3aa18a5fe0957ed0a96587138faaa -->

- **CAT-NFR-001 (Reactive Architecture)**: Non-blocking WebFlux + R2DBC + Reactive Redis stack end-to-end.
- **CAT-NFR-002 (Multi-Tenant Isolation)**: With `app.multitenancy.rls-enabled=true` (set in checked-in `application.properties`), PostgreSQL RLS is enforced on `products` (`FORCE ROW LEVEL SECURITY`) and `outbox_events` (`ENABLE ROW LEVEL SECURITY`) in deployments configured with `app_runtime` (`NOSUPERUSER NOBYPASSRLS`; `local` profile and Docker defaults use `appuser`). `outbox_events` uses `NO FORCE ROW LEVEL SECURITY` (`09-allow-owner-outbox-rls.sql`), which exempts the table owner from RLS policies on that table so its `SECURITY DEFINER` outbox functions can run cross-tenant without `BYPASSRLS`.
- **CAT-NFR-003 (Resilience)**: Resilience4j circuit breakers protect `InventoryServiceProxy` calls. When open, the `default` breaker for single product inventory calls returns `503` via `CustomResponseStatusException`; the `getInventoryByProductCodes` batch breaker falls back to an empty inventory stream.
- **CAT-NFR-004 (Native Image Hints)**: Runtime hints registered via `CatalogServiceRuntimeHints`.
- **CAT-NFR-005 (Consistency & Reliability)**: Transactional outbox (`OutboxService`, `OutboxPublisherService`, `OutboxHousekeepingService`) coordinated by ShedLock (`ShedLockConfig`).

<!-- /coderabbit-ai-generated:v1 -->

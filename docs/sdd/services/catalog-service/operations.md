# Operations: Catalog Service

- **Database**: PostgreSQL (R2DBC runtime pool uses `app_runtime` with RLS in deployments configured with it; the `local` profile and Docker defaults use `appuser` for both R2DBC and Liquibase; Liquibase migrations `01`–`12`).
- **Outbox & Housekeeping**: `OutboxPublisherService` and `OutboxHousekeepingService` run under ShedLock (`ShedLockConfig`). Migration `09-allow-owner-outbox-rls.sql` allows the table owner (`appuser` in CNPG `prod`) to execute `SECURITY DEFINER` outbox claim/reap functions across tenants without granting `BYPASSRLS`.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:300a82a76663568a48feb1241df066733f01e9983989d230d3c994516e7f5ac4 -->

- **Cache**: Reactive Redis (`ReactiveRedisConfig`) and L1 Caffeine `hotPageCache` (20s TTL for first-page cursor reads); cache generation counter stored in Redis (`catalog:product:cache:generation`, atomic `INCR`). When the key is missing (e.g., after a Redis flush), `ProductService` seeds it via `setIfAbsent` with `Instant.now().toEpochMilli()` so low generations still live in `hotPageCache` cannot be reused. A failed transaction cleanup or interrupted process can leave a member in `catalog:product:cache:generation:pending`, which keeps both caches bypassed. Remove an orphaned member only after confirming the corresponding database transaction has ended.

<!-- /coderabbit-ai-generated:v1 -->
- **Downstream Dependency**: `inventory-service` via `InventoryServiceProxy` with circuit breaker.

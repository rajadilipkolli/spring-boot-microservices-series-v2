# Operations: Catalog Service

- **Database**: PostgreSQL (R2DBC runtime pool uses `app_runtime` with RLS in deployments configured with it; the `local` profile and Docker defaults use `appuser` for both R2DBC and Liquibase; Liquibase migrations `01`–`09`).
- **Outbox & Housekeeping**: `OutboxPublisherService` and `OutboxHousekeepingService` run under ShedLock (`ShedLockConfig`). Migration `09-allow-owner-outbox-rls.sql` allows the table owner (`appuser` in CNPG `prod`) to execute `SECURITY DEFINER` outbox claim/reap functions across tenants without granting `BYPASSRLS`.
- **Cache**: Reactive Redis (`ReactiveRedisConfig`); cache generation counter stored in Redis (`catalog:product:cache:generation`, atomic `INCR`).
- **Downstream Dependency**: `inventory-service` via `InventoryServiceProxy` with circuit breaker.

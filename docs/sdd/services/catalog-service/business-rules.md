# Business Rules: Catalog Service

- **CAT-BR-001 (Tenant Isolation via RLS)**: With `app.multitenancy.rls-enabled=true` (set in the checked-in `application.properties`; `false` is only the code fallback when unset), `TenantConnectionFactory` binds tenant context on R2DBC connections. Strict runtime-pool isolation (`app_runtime`, `NOSUPERUSER NOBYPASSRLS`) applies only in deployments configured with `app_runtime` (the `local` profile and Docker defaults use `appuser` for both R2DBC and Liquibase). `products` retains `FORCE ROW LEVEL SECURITY`, while `outbox_events` uses `NO FORCE ROW LEVEL SECURITY` (`09-allow-owner-outbox-rls.sql`), so the table owner bypasses RLS policies on `outbox_events` (`06-add-product-tenant-id-and-rls.sql`, `07-require-product-tenant.sql`, `08-harden-rls-and-runtime-role.sql`).
- **CAT-BR-002 (Outbox Owner RLS)**: `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active while migration `09-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.
- **CAT-BR-003 (Idempotent Create & Soft-Delete Restore)**: `POST /catalog-service/api/catalog` is idempotent by default and restores soft-deleted products. The opt-in `failIfExists=true` mode returns `409` for an active code. Product codes are unique per tenant, ignoring case.
- **CAT-BR-004 (Soft Deletion)**: `DELETE /catalog-service/api/catalog/{id}` marks the product deleted (`05-add-product-deleted-column.yaml`) and returns `200` with the pre-delete response (or empty `404` if not found).
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:515b15a6140f376f8d33f5136e674b6a7d121323038d2b2a8658d395d1909241 -->

- **CAT-BR-005 (Cache Generation Consistency)**: Mutations advance the Redis generation counter using atomic `INCR` before commit. Generation or guard failures roll back the mutation, while failures deleting old cache keys are logged and tolerated and do not prevent commit. Readers bypass both caches while mutations are pending or Redis generation state cannot be read. The guard remains until transaction completion so readers cannot cache the previous committed state under the new generation. (Historical migration `04-product-cache-generation.yaml` is retained for Liquibase checksum compatibility.)

<!-- /coderabbit-ai-generated:v1 -->
- **CAT-BR-006 (Mock Generator Idempotency)**: `POST /catalog-service/api/catalog/generate` requires an `Idempotency-Key` header and accepts `batchSize` in `1..10000`.

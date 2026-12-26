# Business Rules: Catalog Service

- **CAT-BR-001 (Tenant Isolation via RLS)**: Every R2DBC connection sets tenant context via `TenantConnectionFactory`. The runtime pool (`app_runtime`, `NOSUPERUSER NOBYPASSRLS`) is strictly isolated by PostgreSQL RLS (`06-add-product-tenant-id-and-rls.sql`, `07-require-product-tenant.sql`, `08-harden-rls-and-runtime-role.sql`).
- **CAT-BR-002 (Outbox Owner RLS)**: `outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active while migration `09-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.
- **CAT-BR-003 (Idempotent Create & Soft-Delete Restore)**: `POST /catalog-service/api/catalog` is idempotent and restores soft-deleted products rather than failing permanently.
- **CAT-BR-004 (Soft Deletion)**: `DELETE /catalog-service/api/catalog/{id}` marks the product deleted (`05-add-product-deleted-column.yaml`) and returns `200` with the pre-delete response (or empty `404` if not found).
- **CAT-BR-005 (Cache Generation Consistency)**: Redis cache entries are scoped/invalidated via `ProductCacheGeneration` (`04-product-cache-generation.yaml`) to prevent stale reads across mutations.
- **CAT-BR-006 (Mock Generator Idempotency)**: `POST /catalog-service/api/catalog/generate` requires an `Idempotency-Key` header and accepts `batchSize` in `1..10000`.

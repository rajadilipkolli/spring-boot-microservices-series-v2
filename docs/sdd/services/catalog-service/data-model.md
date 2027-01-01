# Data Model: Catalog Service

`catalog-service` uses **Spring Data R2DBC** with **PostgreSQL** and **Liquibase** migrations (`src/main/resources/db/changelog/db.changelog-master.yaml`).

## Liquibase Migrations
| Order | Migration File | Purpose |
| :--- | :--- | :--- |
| 01 | `01-create-product-table.yaml` | Creates the `products` table. |
| 02 | `02-insert-sample-products.yaml` | Seeds sample product records. |
| 03 | `03-create-outbox-events-table.yaml` | Creates the `outbox_events` table for transactional outbox messaging. |
| 04 | `04-product-cache-generation.yaml` | Historical table `product_cache_generation` (retained for Liquibase checksum compatibility; cache generation tracking now lives in Redis `catalog:product:cache:generation`). |
| 05 | `05-add-product-deleted-column.yaml` | Adds soft-delete column to `products`. |
| 06 | `06-add-product-tenant-id-and-rls.sql` | Adds `tenant_id` and enables PostgreSQL RLS. |
| 07 | `07-require-product-tenant.sql` | Enforces non-null tenant requirement on products. |
| 08 | `08-harden-rls-and-runtime-role.sql` | Hardens RLS policies and runtime role (`app_runtime`). |
| 09 | `09-allow-owner-outbox-rls.sql` | Sets `NO FORCE ROW LEVEL SECURITY` on `outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim/reap cross-tenant rows inside `SECURITY DEFINER` outbox functions without `BYPASSRLS`. |
| 10 | `10-add-upper-product-code-index.sql` | Creates partial index `idx_products_tenant_upper_code_active` on `(tenant_id, UPPER(product_code))` where `deleted = false`. |
| 11 | `11-add-product-search-trgm-indexes.sql` | Enables `pg_trgm` and creates partial GIN indexes `idx_products_name_trgm` and `idx_products_description_trgm` where `deleted = false` (used by `ProductRepository` term searches with the `ORDER BY id + 0 ASC` planner hint). |
| 11 | `11-unique-tenant-product-code-ignore-case.sql` | Creates unique index `uq_products_tenant_upper_code` on `(tenant_id, UPPER(product_code))`. |
| 12 | `12-add-tenant-product-counts-and-cursor-index.sql` | Creates partial index `idx_products_tenant_id_active` on `(tenant_id, id)` where `deleted = false` for cursor pagination. |

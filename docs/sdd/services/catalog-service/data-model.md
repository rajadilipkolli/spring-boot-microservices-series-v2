# Data Model: Catalog Service

`catalog-service` uses **Spring Data R2DBC** with **PostgreSQL** and **Liquibase** migrations (`src/main/resources/db/changelog/db.changelog-master.yaml`).

## Liquibase Migrations
| Order | Migration File | Purpose |
| :--- | :--- | :--- |
| 01 | `01-create-product-table.yaml` | Creates the `products` table. |
| 02 | `02-insert-sample-products.yaml` | Seeds sample product records. |
| 03 | `03-create-outbox-events-table.yaml` | Creates the `outbox_events` table for transactional outbox messaging. |
| 04 | `04-product-cache-generation.yaml` | Creates `product_cache_generation` for Redis cache invalidation tracking. |
| 05 | `05-add-product-deleted-column.yaml` | Adds soft-delete column to `products`. |
| 06 | `06-add-product-tenant-id-and-rls.sql` | Adds `tenant_id` and enables PostgreSQL RLS. |
| 07 | `07-require-product-tenant.sql` | Enforces non-null tenant requirement on products. |
| 08 | `08-harden-rls-and-runtime-role.sql` | Hardens RLS policies and runtime role (`app_runtime`). |
| 09 | `09-allow-owner-outbox-rls.sql` | Sets `NO FORCE ROW LEVEL SECURITY` on `outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim/reap cross-tenant rows inside `SECURITY DEFINER` outbox functions without `BYPASSRLS`. |

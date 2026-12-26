# Data Model and Persistence Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`
- **Database Engine**: PostgreSQL
- **Schema Management**: Liquibase (`db.changelog-master.yaml`, migrations `01`–`10`)

---

## 1. Relational Database Tables

### 1.1 `orders`
- **Primary Key**: `id` (`BIGINT`, TSID generated in app via `TsidFactorySupplier`).
- **RLS**: `ENABLE` + `FORCE ROW LEVEL SECURITY` (`tenant_isolation_orders`).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fd59be62e6135b529eded4cdc1a24d727e8898ffd94900b90a94d620ae926c5e -->

| Column | Type | Nullable | Default | Constraints / Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | No | None | PK (`pk_orders`). |
| `tenant_id` | `VARCHAR(64)` | No | `'default'` | Tenant identifier (indexed `idx_orders_tenant_id`). |
| `customer_id` | `BIGINT` | No | None | Customer identifier (indexed `idx_orders_customer_id`). |
| `source` | `TEXT` / `VARCHAR(255)` | Yes | None | Failure source (e.g., `PAYMENT`, `INVENTORY`). |
| `status` | `TEXT` / `VARCHAR(255)` | Yes | None | `OrderStatus` enum name. An SQL insert that omits it stores `NULL`; the Java `Order` entity initializes it to `OrderStatus.NEW`. |
| `delivery_address_line1` | `TEXT` | No | None | Embedded address line 1. |
| `delivery_address_line2` | `TEXT` | Yes | None | Embedded address line 2. |
| `delivery_address_city` | `TEXT` | No | None | Embedded city. |
| `delivery_address_state` | `TEXT` | No | None | Embedded state. |
| `delivery_address_zip_code` | `TEXT` | No | None | Embedded ZIP code. |
| `delivery_address_country` | `TEXT` | No | None | Embedded country. |
| `version` | `TINYINT` / `SMALLINT` | Yes | None | JPA `@Version` optimistic lock. |
| `deleted` | `BOOLEAN` | No | `false` | Soft-deletion flag. |
| `created_by` | `TEXT` | Yes | None | Audit creator. |
| `created_date` | `TIMESTAMPTZ` | Yes | None | Audit creation timestamp. |
| `last_modified_by` | `TEXT` | Yes | None | Audit modifier. |
| `last_modified_date` | `TIMESTAMPTZ` | Yes | None | Audit modification timestamp. |

<!-- /coderabbit-ai-generated:v1 -->

### 1.2 `order_items`
- **Primary Key**: `id` (`BIGINT`, TSID).
- **Foreign Key**: `FK_ORDER_ITEMS_ON_ORDER` (`order_id` -> `orders.id`).
- **Unique Constraint**: `UC_ORDER_ITEMS_PRODUCT_ORDER` (`product_code`, `order_id`).
- **RLS**: `ENABLE` + `FORCE ROW LEVEL SECURITY` (`tenant_isolation_order_items`).

| Column | Type | Nullable | Default | Constraints / Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | No | None | PK (`pk_order_items`). |
| `tenant_id` | `VARCHAR(64)` | No | `'default'` | Tenant identifier (indexed `idx_order_items_tenant_id`). |
| `product_code` | `TEXT` | No | None | Catalog product code. |
| `quantity` | `INT` | No | None | Ordered quantity. |
| `product_price` | `NUMERIC(19,2)` | Yes | None | Unit price snapshot. |
| `order_id` | `BIGINT` | Yes | None | FK to `orders.id` (indexed `idx_order_items_order_id`). |

### 1.3 `event_publication` & `event_publication_archive`
Spring Modulith transactional outbox tables (`id UUID PK`, `listener_id`, `event_type`, `serialized_event`, `publication_date`, `completion_date`, `status`, `completion_attempts`, `last_resubmission_date`), each with a hash index on `serialized_event` and a btree index on `completion_date`.

### 1.4 `processed_messages`
Idempotency table (`message_key VARCHAR(255) PK`, `status VARCHAR(32)`, `result TEXT`, `created_at TIMESTAMPTZ`, `expires_at TIMESTAMPTZ`) with index `idx_processed_messages_expires_at`.

### 1.5 `order_creation_keys`
Transactional idempotency store for `POST /api/orders` (`tenant_id VARCHAR(64)`, `key_digest BYTEA`, `response TEXT`, PK `(tenant_id, key_digest)`). Protected by `FORCE ROW LEVEL SECURITY` (`tenant_isolation_order_creation_keys`).

### 1.6 JobRunr Tables (`10-create-jobrunr-tables.sql`)
Provisioned via Liquibase with `jobrunr.database.skip-create: true` for JobRunr 9.1.1 (through v017):
- `jobrunr_migrations`
- `jobrunr_jobs`
- `jobrunr_recurring_jobs`
- `jobrunr_backgroundjobservers`
- `jobrunr_metadata`
- View: `jobrunr_jobs_stats`

Runtime role `app_runtime` is granted `SELECT` on `jobrunr_jobs_stats` and `SELECT, INSERT, UPDATE, DELETE` on all five JobRunr tables.

---

## 2. Database Functions
- `find_retryable_new_orders(p_cutoff timestamptz)`: `SECURITY DEFINER` SQL function returning `TABLE(id bigint, tenant_id varchar)` for orders in `NEW` status with `last_modified_date < p_cutoff`, ordered by `id ASC`. `EXECUTE` granted only to `app_runtime`.

---

## 3. Liquibase Migration History

| File | Changeset ID | Purpose |
| :--- | :--- | :--- |
| `01-create_orders_table.xml` | `createTable-orders` | Creates `orders` and `order_items`, indexes, FK, and unique constraint. |
| `02-insert-sample-orders.xml` | (sample data) | Inserts sample orders. |
| `03-event_publication_ddl.sql` | `03-event_publication_ddl` | Creates `event_publication` and `event_publication_archive`. |
| `04-add-pg-trgm-search.xml` | `add-pg-trgm-extension`, `create-trgm-indexes` | Enables `pg_trgm` and creates GIN trigram indexes on `orders` and `order_items`. |
| `05-add-order-deleted-column.xml` | `05-add-order-deleted-column` | Adds `deleted BOOLEAN NOT NULL DEFAULT false` to `orders`. |
| `06-add-order-tenant-id-and-rls.sql` | `06-add-order-tenant-id-and-rls` | Adds `tenant_id` and initial permissive RLS policies on `orders` and `order_items`. |
| `07-harden-order-rls-and-runtime-role.sql` | `07-harden-order-rls-and-runtime-role` | Tightens RLS policies, creates `app_runtime` role, grants privileges, creates `find_retryable_new_orders`. |
| `08-processed_messages_ddl.sql` | `08-processed_messages_ddl` | Creates `processed_messages` table and expiry index. |
| `09-order-creation-keys.sql` | `09-order-creation-keys` | Creates `order_creation_keys` with strict RLS and grants to `app_runtime`. |
| `10-create-jobrunr-tables.sql` | `10-create-jobrunr-tables` | Creates JobRunr 9.1.1 schema, indexes, stats view, and grants to `app_runtime`. |

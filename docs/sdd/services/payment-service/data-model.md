# Data Model: Payment Service

`payment-service` uses **jOOQ** with **PostgreSQL** (`payment` schema) and **Liquibase** migrations (`src/main/resources/db/changelog/db.changelog-master.yaml`).

## Liquibase Migrations
| Order | Migration File | Purpose |
| :--- | :--- | :--- |
| 00 | `00-create_payment_schema.xml` | Creates the `payment` schema. |
| 01 | `01-create_customers_table.xml` | Creates `payment.customers`. |
| 02 | `02-insert-sample-customers.sql` | Seeds sample customer records. |
| 03 | `03-convert-customer-balances-to-numeric.xml` | Converts customer balance columns to `NUMERIC`. |
| 04 | `04-create_payment_operations_table.xml` | Creates `payment.payment_operations`. |
| 05 | `05-create_ledger_entries_table.xml` | Creates `payment.ledger_entries`. |
| 06 | `06-create_outbox_events_table.xml` | Creates `payment.outbox_events`. |
| 07 | `07-create_shedlock_table.xml` | Creates ShedLock coordination table. |
| 08 | `08-add-customer-deleted-column.xml` | Adds soft-delete column to `payment.customers`. |
| 09 | `09-add-tenant-id-and-rls.sql` | Adds `tenant_id` and enables PostgreSQL RLS. |
| 10 | `10-scope-unique-constraints-and-harden-rls.sql` | Scopes unique constraints by tenant and hardens RLS. |
| 11 | `11-processed_messages_ddl.sql` | Creates `payment.processed_messages` for consumer deduplication. |
| 12 | `12-create_dlt_records_table.sql` | Creates `payment.dlt_records` for persisted DLT inspection and replay. |
| 13 | `13-allow-owner-outbox-rls.sql` | Sets `NO FORCE ROW LEVEL SECURITY` on `payment.outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim/reap cross-tenant rows inside `SECURITY DEFINER` outbox functions without `BYPASSRLS`. |

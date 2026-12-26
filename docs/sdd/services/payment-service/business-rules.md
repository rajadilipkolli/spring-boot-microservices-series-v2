# Business Rules: Payment Service

- **PAY-BR-001 (jOOQ-Only Persistence)**: Persistence uses **jOOQ (PostgreSQL) exclusively** (`DSLContext` + repository implementations). JPA, Hibernate, `@Entity`, and `JpaRepository` are prohibited.
- **PAY-BR-002 (Tenant Isolation via RLS)**: PostgreSQL RLS is enforced across `payment` schema tables (`09-add-tenant-id-and-rls.sql`, `10-scope-unique-constraints-and-harden-rls.sql`) using `PaymentTenantSupport`.
- **PAY-BR-003 (Outbox Owner RLS)**: `payment.outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active while migration `13-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.
- **PAY-BR-004 (Tenant Selection for Customer Creation)**: When JWT auth is disabled, `X-Tenant-Id` selects the tenant; when enabled, the JWT `tenant_id` claim is authoritative (missing/blank returns `400`, header ignored).
- **PAY-BR-005 (Customer Balance Preservation)**: `PUT /{id}` updates profile and `amountAvailable` while preserving `amountReserved`. `DELETE /{id}` is a soft-delete returning `200 OK` with pre-delete `CustomerResponse`.
- **PAY-BR-006 (DLT Admin RBAC & Replay Semantics)**: `/api/admin/dlt/records` requires a valid bearer token with Keycloak `retailstore-webapp` client role `ADMIN`. Replay increments retry count and marks `REPLAYED` only after Kafka acknowledges publication.

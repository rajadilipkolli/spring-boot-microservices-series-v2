# Operations: Payment Service

- **Database**: PostgreSQL (`payment` schema), Liquibase migrations `00`–`13`.
- **Outbox & Reconciliation**: `OutboxPublisher` and `PaymentReconciler` coordinated by ShedLock (`ShedLockConfig`). Migration `13-allow-owner-outbox-rls.sql` allows the table owner (`appuser` in CNPG `prod`) to execute `SECURITY DEFINER` outbox claim/reap functions across tenants without `BYPASSRLS`.
- **DLT Administration**: Operate via `/payment-service/api/admin/dlt/records` (`GET`, `GET /{id}`, `POST /{id}/replay`, `POST /{id}/quarantine`) with a bearer token carrying the `retailstore-webapp` `ADMIN` role.

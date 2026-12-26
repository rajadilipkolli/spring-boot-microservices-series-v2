# Architecture: Payment Service

- **Entry Point**: `PaymentApplication`.
- **Persistence**: jOOQ (`JooqConfig`, `TsidRecordListener`, `CustomerRepositoryImpl`, `CustomerBalanceRepository`, `CustomerDAO`, `LedgerRepositoryImpl`, `PaymentOperationRepositoryImpl`, `OutboxEventRepositoryImpl`) with PostgreSQL RLS (`PaymentTenantSupport`).
- **Payment Engine & Strategies**: `PaymentOperationEngine`, `PaymentProviderPort`, `InternalLedgerAdapter`, `TimeoutGuardedPaymentProvider`, `OrderPricingCalculator`, `ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, `ReleaseLedgerOperationStrategy`.
- **Reconciliation & Outbox**: `PaymentReconciler`, `OutboxPublisher`, `ShedLockConfig`, `KafkaListenerConfig`, `PaymentOrderManageService`.
- **Order Proxy**: `OrderProxyService`, `OrderServiceProxy` (`HttpClientConfig`).
- **Controllers**: `CustomerController` (`CustomerApi`), `CustomerService`, `CustomerMapper`, `GlobalExceptionHandler`.

## Outbox & PostgreSQL RLS

- `payment.outbox_events` keeps `ENABLE ROW LEVEL SECURITY` active so the runtime pool (`app_runtime`, `NOSUPERUSER NOBYPASSRLS`) remains strictly tenant-isolated.
- Migration `13-allow-owner-outbox-rls.sql` sets `NO FORCE ROW LEVEL SECURITY` on `payment.outbox_events` so the table owner (`appuser` in CNPG `prod`) can claim and reap cross-tenant rows inside its `SECURITY DEFINER` outbox functions without granting `BYPASSRLS` to any role.

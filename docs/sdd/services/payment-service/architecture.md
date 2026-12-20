# Architecture: Payment Service

- **Entry Point**: `PaymentApplication`.
- **Persistence**: jOOQ (`JooqConfig`, `TsidRecordListener`, `CustomerRepositoryImpl`, `CustomerBalanceRepository`, `CustomerDAO`, `LedgerRepositoryImpl`, `PaymentOperationRepositoryImpl`, `OutboxEventRepositoryImpl`) with PostgreSQL RLS (`PaymentTenantSupport`).
- **Payment Engine & Strategies**: `PaymentOperationEngine`, `PaymentProviderPort`, `InternalLedgerAdapter`, `TimeoutGuardedPaymentProvider`, `OrderPricingCalculator`, `ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, `ReleaseLedgerOperationStrategy`.
- **Reconciliation & Outbox**: `PaymentReconciler`, `OutboxPublisher`, `ShedLockConfig`, `KafkaListenerConfig`, `PaymentOrderManageService`.
- **Order Proxy**: `OrderProxyService`, `OrderServiceProxy` (`HttpClientConfig`).
- **Controllers**: `CustomerController` (`CustomerApi`), `CustomerService`, `CustomerMapper`, `GlobalExceptionHandler`.

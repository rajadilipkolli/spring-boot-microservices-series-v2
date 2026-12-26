# Domain Model: Payment Service

| Type | Responsibility |
| :--- | :--- |
| `CustomerController` / `CustomerApi` / `CustomerService` / `CustomerMapper` | REST API and service layer for customer CRUD and order history proxy. |
| `CustomerRepositoryImpl` / `CustomerBalanceRepository` / `CustomerDAO` | jOOQ repositories for customer accounts and available/reserved balances. |
| `PaymentOperationEngine` / `PaymentOperationRepositoryImpl` | Executes durable payment operations backed by `payment_operations`. |
| `LedgerRepositoryImpl` | Stores an operation entry per downstream operation (`ledger_entries`). |
| `ReserveLedgerOperationStrategy`, `CaptureLedgerOperationStrategy`, `ReleaseLedgerOperationStrategy` | Ledger operation strategies for saga reserve, capture, and release. |
| `PaymentProviderPort` / `InternalLedgerAdapter` / `TimeoutGuardedPaymentProvider` | Provider port with timeout guard around internal ledger adapter. |
| `OrderPricingCalculator` | Computes order payment amounts. |
| `OutboxEventRepositoryImpl` / `OutboxPublisher` | Transactional outbox storage and scheduled Kafka publisher. |
| `DltRecordService` / `DltAdminController` | Persisted DLT inspection, replay, and quarantine. |

# Functional Requirements: Payment Service

- **PAY-FR-001 (Customer CRUD & Lookup)**: `GET` (paged `FindCustomersQuery`), `GET /{id}`, `GET /name/{name}`, `GET /by-email`, `POST` (`201`/`409`), `PUT /{id}`, `DELETE /{id}` (soft-delete).
- **PAY-FR-002 (Customer Orders Proxy)**: `GET /{id}/orders` proxies to `order-service` via `OrderProxyService` / `OrderServiceProxy`.
- **PAY-FR-003 (Payment Reserve / Capture / Release)**: Execute durable ledger operations via `PaymentOperationEngine` and ledger strategies.
- **PAY-FR-004 (Kafka Event Consumption & Deduplication)**: Consume and dispatch order events via `KafkaListenerConfig` / `PaymentOrderManageService`; deduplicate via operation keys in `PaymentOperationEngine` and downstream keys in `InternalLedgerAdapter`.
- **PAY-FR-005 (Transactional Outbox)**: Persist and publish payment events from `payment.outbox_events` via `OutboxPublisher` under ShedLock.
- **PAY-FR-006 (Reconciliation)**: Run scheduled reconciliation via `PaymentReconciler` (`ShedLockConfig`).
- **PAY-FR-007 (DLT Administration)**: Expose `GET /api/admin/dlt/records`, `GET /{id}`, `POST /{id}/replay`, `POST /{id}/quarantine` (`ADMIN` role required).

# Open Questions: Catalog Service

- **CAT-Q-001 (Inventory Enrichment Fallback)**: When `inventory-service` circuit breaker is open, `CustomResponseStatusException` returns `503`. Confirm whether `fetchInStock=true` should fail closed (`503`) or degrade gracefully with unknown availability.
- **CAT-Q-002 (Outbox Retention Window)**: Verify configured retention duration used by `OutboxHousekeepingService` in production profiles.

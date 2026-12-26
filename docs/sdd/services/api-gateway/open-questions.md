# Open Questions: API Gateway

- **GW-Q-001 (Generation `Idempotency-Key` Forwarding)**: `POST /api/v1/generate` generates a fresh UUID per workflow instead of forwarding the caller's `Idempotency-Key`, so client retries trigger new downstream batch keys (`api-contracts.md`). Confirm whether caller-supplied keys should be forwarded or rejected if duplicated.
- **GW-Q-002 (Payment Service in Generation)**: `GenerationOrchestrator` calls `catalog-service`, `inventory-service`, and `order-service`, but not `payment-service`. Confirm whether customer/balance seeding should be added to the orchestrator.

# Data Model: API Gateway

`api-gateway` is a **stateless** reactive edge gateway and owns **no relational database, schema, or Liquibase migrations**.

- **Transient External State**:
  - **Redis**: Used exclusively by `RateLimiterConfiguration` (`RequestRateLimiter`) to store distributed token-bucket counters for the `/order-service/**` route.
- **In-Memory Request Models**:
  - See [Domain Model](domain-model.md) for `GenerationResponse`, `ServiceResult`, and `ServiceType`.

# Data Model: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

`retail-store-webapp` owns **no** relational database schema or Liquibase migrations. All durable domain data lives in downstream services (`catalog-service`, `inventory-service`, `order-service`, `payment-service`) and **Keycloak**.

## Ephemeral State
- **HTTP Session**: Stores `CartState` (`CartItem` list) for the active user session.
- **OAuth2 Authorized Client Store**: Caches `authorization_code` user tokens and `client_credentials` service-account tokens in memory.
- **Keycloak User Attributes**: Manages `tenant_id` attribute on realm users (`retailstore` realm).

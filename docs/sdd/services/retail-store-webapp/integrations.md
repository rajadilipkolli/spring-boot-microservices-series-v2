# Integrations: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Downstream Microservices (via `api-gateway`)
All HTTP interface clients in `com.example.retailstore.webapp.clients` route through `api-gateway` and propagate `Authorization: Bearer <token>`; the configured `X-Tenant-Id` header is sent only when multitenancy is enabled and `TenantContext` contains a tenant.

| Client Interface | Base Path | Auth Registration |
| :--- | :--- | :--- |
| `CatalogServiceClient` | `/catalog-service` | `retailstore-webapp` (`authorization_code`) |
| `InventoryServiceClient` | `/inventory-service` | `retailstore-webapp` (`authorization_code`) |
| `OrderServiceClient` | `/order-service` | `retailstore-webapp` (`authorization_code`) |
| `CustomerServiceClient.getOrCreateCustomer` | `/payment-service/api/customers` | `retailstore-webapp-client` (`client_credentials`) |
| `CustomerServiceClient.createTenantCustomer` | `/payment-service/api/customers` | `retailstore-webapp` (`authorization_code`) |
| `CustomerServiceClient.getCustomerByName/Email` | `/payment-service/api/customers/...` | `retailstore-webapp` (`authorization_code`) |

## 2. Keycloak Integration
- **OIDC Login/Logout**: `spring.security.oauth2.client.provider.retailstore-webapp.issuer-uri=${REALM_URL}`.
- **Service Account**: `retailstore-webapp-client` uses `client_credentials`; `service-account-retailstore-webapp` requires `tenant_id=default` attribute so `payment-service` accepts registration calls.
- **Admin Client** (`KeycloakRegistrationService`): Uses `keycloak.realm`, `keycloak.admin-client-id`, `keycloak.admin-username`, `keycloak.admin-password` to create, search, update `tenant_id`, and delete users by immutable ID or username.

# Traceability Matrix: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

| ID | Description | Source Symbols | Tests |
| :--- | :--- | :--- | :--- |
| `WEB-FR-001` | Root redirect & OIDC login | `ProductViewController#index`, `SecurityConfig` | `SecurityConfigTest`, `retailstore.spec.ts` |
| `WEB-FR-002` | Self-registration (`client_credentials`) | `RegistrationRestController`, `UserRegistrationService#registerUserAndCustomer`, `CustomerServiceClient#getOrCreateCustomer` | `UserRegistrationServiceTest`, `RegistrationControllerIT`, `retailstore.spec.ts` |
| `WEB-FR-003` | Authenticated catalog & admin product create | `ProductRestController`, `CatalogServiceClient`, `products-admin.js` | `ProductControllerIT`, `DownstreamTokenPropagationIT`, `retailstore.spec.ts` |
| `WEB-FR-004` | Cart & order checkout | `CartController`, `CartService`, `OrderRestController`, `OrderService` | `CartControllerIT`, `OrderControllerIT`, `retailstore.spec.ts` |
| `WEB-FR-005` | Admin inventory management | `InventoryRestController`, `InventoryViewController` | `InventoryControllerTest`, `DownstreamTokenPropagationIT`, `retailstore.spec.ts` |
| `WEB-FR-006` | Tenant onboarding + verification + resume | `TenantOnboardingRestController#onboardTenant`, `UserRegistrationService#onboardTenant`, `verifyCustomerTenant` | `UserRegistrationServiceTest`, `TenantOnboardingControllerIT`, `retailstore.spec.ts` |
| `WEB-FR-007` | User search & bulk reassignment | `TenantOnboardingRestController#searchUsers`, `reassignUsersTenant`, `reassign-tenant.js` | `UserRegistrationServiceTest`, `TenantOnboardingControllerIT`, `retailstore.spec.ts` |
| `WEB-BR-003` | Immutable-ID cleanup compensation | `IdentityProviderPort#registerUserAndReturnId`, `deleteUserById` | `UserRegistrationServiceTest` |

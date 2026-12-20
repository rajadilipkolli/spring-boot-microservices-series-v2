# Structural Architecture Specification: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Package Layout

```text
com.example.retailstore.webapp
├── RetailStoreWebappApplication.java          # Spring Boot entry point
├── clients/                                   # RestClient HTTP interface clients -> api-gateway
│   ├── ClientsConfig.java                     # OAuth2 & tenant-propagating RestClient config
│   ├── catalog/                               # CatalogServiceClient, ProductRequest, ProductResponse
│   ├── customer/                              # CustomerServiceClient, CustomerRequest, CustomerResponse
│   ├── inventory/                             # InventoryServiceClient, InventoryUpdateRequest, InventoryResponse
│   └── order/                                 # OrderServiceClient, Order/Address/Confirmation DTOs
├── config/
│   ├── ApplicationProperties.java             # App config properties
│   ├── KeycloakProperties.java                # Keycloak realm/admin settings
│   ├── SecurityConfig.java                    # SecurityFilterChain, OIDC login/logout, CSP, CSRF
│   ├── SecurityConstants.java                 # PUBLIC_URLS whitelist
│   └── WebConfig.java                         # MVC configuration
├── exception/
│   ├── InvalidRequestException.java           # 400 error wrapper
│   ├── KeyCloakException.java                 # Keycloak admin failure
│   ├── ResourceNotFoundException.java         # 404 domain error
│   ├── RestExceptionHandler.java              # RFC 7807 ProblemDetail for @RestController
│   ├── UserAlreadyExistsException.java        # 409 duplicate user
│   └── ViewExceptionHandler.java              # Error views for MVC controllers
├── model/
│   ├── CartItem.java                          # Session cart line item
│   ├── CartState.java                         # Session cart aggregate
│   ├── request/                               # RegistrationRequest, TenantOnboardingRequest,
│   │                                          # TenantReassignmentRequest, BulkTenantReassignmentRequest
│   └── response/                              # TenantOnboardingResponse, UserSummary
├── services/
│   ├── CartService.java                       # Cart manipulation logic
│   ├── IdentityProviderPort.java              # Port for IdP operations (Keycloak abstraction)
│   ├── KeycloakRegistrationService.java       # Keycloak Admin Client adapter
│   ├── OrderService.java                      # Order checkout orchestration
│   ├── SecurityHelper.java                    # OIDC claims & username/email helpers
│   └── UserRegistrationService.java           # Registration, onboarding, resume, reassignment
└── web/controller/
    ├── CartController.java                    # REST: /api/carts
    ├── CartViewController.java                # View: /cart
    ├── InventoryRestController.java           # REST: /api/inventory (ADMIN)
    ├── InventoryViewController.java           # View: /inventory (ADMIN)
    ├── LoginController.java                   # View: /login
    ├── OrderRestController.java               # REST: /api/orders
    ├── OrderViewController.java               # View: /orders
    ├── ProductRestController.java             # REST: /api/products (POST is ADMIN)
    ├── ProductViewController.java             # View: /, /products
    ├── RegistrationRestController.java        # REST: /api/register (public)
    ├── RegistrationViewController.java        # View: /registration (public)
    ├── TenantOnboardingRestController.java    # REST: /api/admin/tenants/** (ADMIN)
    └── TenantOnboardingViewController.java    # View: /admin/tenants, /admin/tenants/reassign (ADMIN)
```

---

## 2. Static Assets & Templates
- **Templates**: `src/main/resources/templates/` (Thymeleaf + Layout Dialect): `layout.html`, `products.html`, `cart.html`, `orders.html`, `inventory.html`, `login.html`, `registration.html`, `tenants.html`, `reassign-tenant.html`.
- **Scripts**: `src/main/resources/static/js/`: `products-admin.js`, `tenants.js`, `reassign-tenant.js` (external files required by CSP `script-src 'self' 'unsafe-eval'`).

---

## 3. Technology Stack
- **Java**: `25` (with virtual threads enabled: `spring.threads.virtual.enabled=true`)
- **Framework**: Spring Boot MVC + Thymeleaf + Spring Security OAuth2 Client
- **HTTP Client**: Spring `RestClient` with `@HttpExchange` interfaces and `@ClientRegistrationId`
- **Identity Provider**: Keycloak (`keycloak-admin-client`)
- **Validation & Errors**: Jakarta Validation + RFC 7807 `ProblemDetail`
- **Testing**: JUnit 5/6, MockMvcTester, Testcontainers (Keycloak), WireMock, Playwright

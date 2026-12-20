# Component Diagram: Retail Store Webapp

```mermaid
flowchart TD
    Controllers["MVC & REST Controllers"] --> Security["SecurityConfig (OIDC, CSRF, CSP)"]
    Controllers --> CartSvc["CartService (Session)"]
    Controllers --> OrderSvc["OrderService"]
    Controllers --> RegSvc["UserRegistrationService"]
    RegSvc --> IdP["IdentityProviderPort / KeycloakRegistrationService"]
    RegSvc --> CustClient["CustomerServiceClient"]
    OrderSvc --> CustClient
    OrderSvc --> OrderClient["OrderServiceClient"]
    Controllers --> CatClient["CatalogServiceClient"]
    Controllers --> InvClient["InventoryServiceClient"]
```

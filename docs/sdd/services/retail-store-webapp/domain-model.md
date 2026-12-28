# Domain Model & DTOs: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Local Session Models
- `CartState`: Holds the user's shopping cart items in the HTTP session.
- `CartItem`: Individual product line item (`productCode`, `productName`, `price`, `quantity`).

## 2. Registration & Tenant Admin DTOs
- `RegistrationRequest`: `username`, `email`, `firstName`, `lastName`, `password`, `phone`, `addressLine1`, `addressLine2`, `city`, `state`, `zipCode`, `country`.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:23713748331afd239451eac822325155e33b761e828fc31330683a4d3f88a82c -->

- `TenantOnboardingRequest`: Same fields as `RegistrationRequest` plus `tenantId` (`^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$`) and optional `initialBalance` (`DecimalMin("0.01")`).
- `TenantOnboardingResponse`: `tenantId`, `username`, `customerId`, `message`.
- `TenantReassignmentRequest`: `tenantId` (`^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$`, max 64).
- `BulkTenantReassignmentRequest`: `usernames` (non-empty list of non-blank strings), `tenantId` (same rule as single reassignment).

<!-- /coderabbit-ai-generated:v1 -->
- `UserSummary`: `username`, `email`, `firstName`, `lastName`, `tenantId`.

## 3. Downstream Client DTOs
- **Catalog**: `ProductRequest` (`productCode`, `productName`, `description`, `imageUrl`, `price: BigDecimal`), `ProductResponse`.
- **Customer**: `CustomerRequest`, `CustomerResponse` (includes `customerId` serialized as string, contact/address fields, `amountAvailable`, and `tenantId` with a backwards-compatible 11-arg constructor).
- **Inventory**: `InventoryUpdateRequest`, `InventoryResponse`.
- **Order**: `CreateOrderRequest`, `OrderItemRequest`, `OrderItemResponse`, `OrderResponse`, `OrderConfirmationDTO`, `Address`.

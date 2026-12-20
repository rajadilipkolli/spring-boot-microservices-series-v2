# Domain Model & DTOs: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Local Session Models
- `CartState`: Holds the user's shopping cart items in the HTTP session.
- `CartItem`: Individual product line item (`productId`, `productCode`, `productName`, `price`, `quantity`).

## 2. Registration & Tenant Admin DTOs
- `RegistrationRequest`: `username`, `email`, `firstName`, `lastName`, `password`, `phone`, `addressLine1`, `addressLine2`, `city`, `state`, `zipCode`, `country`.
- `TenantOnboardingRequest`: Same fields as `RegistrationRequest` plus `tenantId` (`^[a-z0-9][a-z0-9_-]{1,31}$`) and optional `initialBalance` (`DecimalMin("0.01")`).
- `TenantOnboardingResponse`: `tenantId`, `username`, `customerId`, `message`.
- `TenantReassignmentRequest`: `tenantId` (`^[a-zA-Z0-9][a-zA-Z0-9._-]*$`, max 64).
- `BulkTenantReassignmentRequest`: `usernames` (non-empty list of non-blank strings), `tenantId`.
- `UserSummary`: `username`, `email`, `firstName`, `lastName`, `tenantId`.

## 3. Downstream Client DTOs
- **Catalog**: `ProductRequest` (`productCode`, `productName`, `description`, `imageUrl`, `price: BigDecimal`), `ProductResponse`.
- **Customer**: `CustomerRequest`, `CustomerResponse` (includes `customerId` serialized as string, contact/address fields, `amountAvailable`, and `tenantId` with a backwards-compatible 11-arg constructor).
- **Inventory**: `InventoryUpdateRequest`, `InventoryResponse`.
- **Order**: `CreateOrderRequest`, `OrderItemRequest`, `OrderItemResponse`, `OrderResponse`, `OrderConfirmationDTO`, `Address`.

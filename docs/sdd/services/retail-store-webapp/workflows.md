# Workflows: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Self-Registration (`POST /api/register`)
1. Anonymous user submits `/registration` form (`RegistrationRequest`).
2. `UserRegistrationService.registerUserAndCustomer` creates the Keycloak user under `default` tenant and captures the immutable `userId`.
3. Calls `CustomerServiceClient.getOrCreateCustomer` annotated with `@ClientRegistrationId("retailstore-webapp-client")` (`client_credentials`).
4. On `400`/`401`/`409`, compensates by deleting `userId` in Keycloak and rethrows. On success, redirects UI to `/login?registrationSuccess=true`.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9df476ae6ca4d53b6645acd5ff4317a9c9db8045311ae1797737647dfe930064 -->

## 2. Admin Tenant Onboarding (`POST /api/admin/tenants`)
1. Admin submits `/admin/tenants` (`TenantOnboardingRequest`).
2. Creates Keycloak user with `tenant_id = request.tenantId()`, capturing immutable `userId`.
3. Calls `CustomerServiceClient.createTenantCustomer` (`@ClientRegistrationId("retailstore-webapp")`).
4. `verifyCustomerTenant` compares `CustomerResponse.tenantId` with `request.tenantId()` and returns a `409` on mismatch. It skips the comparison when `CustomerResponse.tenantId` is null, so successful onboarding does not always establish customer tenant ownership.
5. **Resume path**: If Keycloak returns `UserAlreadyExistsException` and the existing user already has the exact same `tenantId`, skips user creation and resumes step 3–4.

<!-- /coderabbit-ai-generated:v1 -->

## 3. Admin User Search & Bulk Reassignment (`/admin/tenants/reassign`)
1. Admin searches users (`GET /api/admin/tenants/users?query=...`). Client tracks `searchGeneration` so stale responses never overwrite newer results.
2. Admin checks individual users or **Select All**, enters target `tenantId`, and submits `PUT /api/admin/tenants/users`.
3. Backend updates each user independently in Keycloak, returning `BulkReassignmentResult` (`usernames`, `updatedCount`, `failed`, `failedCount`, `message`) with `200 OK` (all succeeded) or `207 Multi-Status` (partial/full failure).
4. UI displays the success/warning banner (including the untransferred-data notice) and refreshes the table with `runSearch(true)` to preserve the alert.

## 4. Authenticated Order Checkout
1. User browses `/products` (`GET /api/products?page=0`), adds items to session cart (`/cart`).
2. Submits order (`POST /api/orders` → `200`), views order history (`/orders`, `GET /api/orders`).

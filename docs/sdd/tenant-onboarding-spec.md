# Spec: Tenant Onboarding & User Reassignment

## 1. Goal
Allow administrators to onboard new tenants and reassign existing users' `tenant_id` safely across Keycloak and `payment-service` without weakening `api-gateway`'s JWT claim enforcement.

## 2. Tenant Alignment Verification (`CustomerResponse.tenantId`)
- `payment-service` includes `tenantId` in `CustomerResponse` (populated from `CustomersRecord.getTenantId()`), with a backwards-compatible 11-arg constructor for existing callers/tests.
- `retail-store-webapp`'s `UserRegistrationService.verifyCustomerTenant(...)` compares `customerResponse.tenantId()` against the requested `tenantId` whenever `tenantId` is present in the response.
- If they differ (for example, because `api-gateway` enforced the caller JWT's `tenant_id` claim instead of an `X-Tenant-Id` header), onboarding fails loudly with `409 Conflict` instead of silently reporting success.

## 3. Resumable Onboarding on Ambiguous Payment Failure
- When `identityProviderPort.registerUserAndReturnId(...)` fails with `UserAlreadyExistsException` during `onboardTenant(...)`, `UserRegistrationService` checks whether the existing Keycloak user belongs to the **exact same `tenantId`**.
- If the existing user matches both `username` and `tenantId`, onboarding resumes by calling `customerServiceClient.createTenantCustomer(...)` (get-or-create in `payment-service`) and verifying `customerResponse.tenantId()`.
- If the existing user belongs to a different tenant, the original `UserAlreadyExistsException` (`409`) is rethrown.

## 4. Compensation by Immutable Keycloak User ID
- `IdentityProviderPort` exposes `registerUserAndReturnId(...)` and `deleteUserById(...)`.
- On explicit payment rejection (`400`, `401`, or `409`), `UserRegistrationService` deletes the created account by its immutable Keycloak user ID (falling back to `deleteUserByUsername` only if no ID was returned), avoiding accidental deletion of a replacement account.

## 5. User Reassignment & Bulk Outcomes
- **Customer Data Isolation Notice**: Single and bulk reassignment responses explicitly warn that existing customer records, balances, and orders remain under their previous tenant and are not transferred; users must re-login for the new `tenant_id` claim to take effect.
- **Per-User Bulk Outcomes**: `PUT /api/admin/tenants/users` processes each user independently and returns `usernames` (updated), `updatedCount`, `failed` (`username -> error`), `failedCount`, and `message`. Returns `200 OK` when all succeed and `207 Multi-Status` on partial or full failure.

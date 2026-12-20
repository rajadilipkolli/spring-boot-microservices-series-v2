# Open Questions & Known Risks: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

- **WEB-Q-001 (Cross-Tenant Onboarding Token Scope)**: When an admin whose JWT carries `tenant_id=default` onboards a new tenant `acme-corp`, `api-gateway` enforces the JWT claim and forwards `X-Tenant-Id: default` to `payment-service`. `UserRegistrationService.verifyCustomerTenant` now fails loudly with `409 Conflict` instead of silently succeeding, but true cross-tenant customer creation will require either a privileged cross-tenant admin endpoint in `payment-service` or a token minted for the target tenant.
- **WEB-Q-002 (Customer Data Transfer on Tenant Reassignment)**: Reassignment updates only Keycloak's `tenant_id` attribute. Existing customer records, balances, and orders remain under the previous tenant due to PostgreSQL RLS. Decide whether a cross-tenant data migration tool is required.
- **WEB-Q-003 (Testcontainers Keycloak Client Secret Alignment)**: `RegistrationControllerIT` currently fails when requesting a `client_credentials` token if the test realm's `retailstore-webapp` client secret does not match `demo-throwaway-oauth-secret`. Align the test realm JSON / Terraform configuration with `application.properties`.
- **WEB-Q-004 (Reassigning Users via Immutable ID)**: Bulk reassignment resolves accounts by username at update time. Switching the UI/API to pass immutable Keycloak user IDs would harden against concurrent username renames/recreation.

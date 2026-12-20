# Open Questions & Known Risks: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:10476e001b932977f790d9de0ea159ca8337cd21c2fd7eab04e1487360b3cbe0 -->

- **WEB-Q-001 (Cross-Tenant Onboarding Token Scope)**: When an admin whose JWT carries `tenant_id=default` onboards a new tenant `acme-corp`, `api-gateway` enforces the JWT claim and forwards `X-Tenant-Id: default` to `payment-service`. `UserRegistrationService.verifyCustomerTenant` returns `409 Conflict` if the response contains a different tenant ID. It skips the comparison if the response tenant ID is null, so successful onboarding does not always establish customer tenant ownership. True cross-tenant customer creation will require either a privileged cross-tenant admin endpoint in `payment-service` or a token minted for the target tenant.
- **WEB-Q-002 (Customer Data Transfer on Tenant Reassignment)**: Reassignment updates only Keycloak's `tenant_id` attribute. Existing customer records, balances, and orders remain under the previous tenant due to PostgreSQL RLS. Decide whether a cross-tenant data migration tool is required.
- **WEB-Q-003 (Testcontainers Keycloak Client Secret Alignment)**: `RegistrationControllerIT` currently fails when requesting a `client_credentials` token if the test realm's `retailstore-webapp` client secret does not match `demo-throwaway-oauth-secret`. Align the test realm JSON / Terraform configuration with `application.properties`.
- **WEB-Q-004 (Reassigning Users via Immutable ID)**: Bulk reassignment resolves accounts by username at update time. Switching the UI/API to pass immutable Keycloak user IDs would harden against concurrent username renames/recreation.

<!-- /coderabbit-ai-generated:v1 -->

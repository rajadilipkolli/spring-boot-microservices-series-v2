# Business Rules & Invariants: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

- **WEB-BR-001 (No Unauthenticated Catalog Reads)**: `/products/**` and `/api/products/**` require authentication so every catalog query carries a valid JWT with `tenant_id` for PostgreSQL RLS enforcement.
- **WEB-BR-002 (Gateway Claim Precedence)**: `retail-store-webapp` never expects `X-Tenant-Id` to override the JWT `tenant_id` claim enforced by `api-gateway`. During onboarding, if `payment-service` returns a `tenantId` different from the requested `tenantId`, onboarding fails loudly with `409 Conflict`.
- **WEB-BR-003 (Immutable-ID Registration Compensation)**: Explicit `payment-service` rejections (`HTTP 400`, `401`, `409`) trigger deletion using the immutable Keycloak user ID returned at creation (falling back to username lookup only if no ID was returned). Ambiguous failures (timeouts, `5xx`) do **not** delete the user.
- **WEB-BR-004 (Resumable Same-Tenant Onboarding)**: When onboarding hits `UserAlreadyExistsException`, it resumes customer creation **only** if the existing Keycloak user has the exact same `username` and `tenant_id`.
- **WEB-BR-005 (Reassignment Data Isolation Notice)**: Reassigning a user's `tenant_id` updates Keycloak only; existing customer records, balances, and orders remain under the previous tenant and are not transferred. Responses state this explicitly, and users must re-login for the new claim to take effect.
- **WEB-BR-006 (Decimal Price Preservation)**: Product prices submitted via `products-admin.js` are validated with `/^\d+(\.\d+)?$/` and serialized as raw decimal strings rather than JS `Number` to preserve exact `BigDecimal` precision.
- **WEB-BR-007 (CSP Compliance)**: Content Security Policy enforces `script-src 'self' 'unsafe-eval'`; all page scripts live in `src/main/resources/static/js/*.js` rather than inline `<script>` tags.

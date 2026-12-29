# Functional Requirements: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

- **WEB-FR-001 (Authentication & Root Redirect)**:
  - Unauthenticated `GET /` redirects to `/login`. Authenticated `GET /` redirects to `/products`.
  - Users sign in via Keycloak OIDC (`authorization_code`) and receive `ROLE_*` authorities mapped from `resource_access.<clientId>.roles`.
- **WEB-FR-002 (Self-Registration)**:
  - Anonymous users submit `POST /api/register` from `/registration`.
  - Creates the user in Keycloak under `app.multitenancy.default-tenant` (`default`) and creates the customer in `payment-service` using `client_credentials` (`retailstore-webapp-client`).
- **WEB-FR-003 (Catalog Browsing & Admin Product Creation)**:
  - Authenticated users view paginated tenant-scoped products on `/products` (`GET /api/products?page=0`).
  - Users with `ROLE_ADMIN` see the Create Product form and submit `POST /api/products` preserving decimal precision.
- **WEB-FR-004 (Shopping Cart & Checkout)**:
  - Authenticated users manage items in a session-backed cart (`/cart`, `/api/cart`), place orders (`POST /api/orders`), and view order history (`/orders`, `GET /api/orders`).
- **WEB-FR-005 (Admin Inventory Management)**:
  - `GET /api/inventory` requires authentication but does not enforce a `ROLE_ADMIN` check, so authenticated non-admin requests may reach the inventory client.
  - `GET /inventory` (view) and `PUT /inventory` (update) require `ROLE_ADMIN`; non-admins receive `403`.
- **WEB-FR-006 (Admin Tenant Onboarding)**:
  - Users with `ROLE_ADMIN` submit `POST /api/admin/tenants` on `/admin/tenants`.
  - Creates the Keycloak user with `tenant_id`, creates the customer in `payment-service`, verifies `CustomerResponse.tenantId`, and supports resuming when the Keycloak user already exists in the exact same tenant.
- **WEB-FR-007 (Admin User Search & Bulk Tenant Reassignment)**:
  - Users with `ROLE_ADMIN` search Keycloak users on `/admin/tenants/reassign` (`QUERY /api/admin/tenants/users?query=...`), select individual or all users, and bulk-reassign via `PUT /api/admin/tenants/users`.

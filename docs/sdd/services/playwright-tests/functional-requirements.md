# Functional Requirements: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

- **PW-FR-001 (Unauthenticated Root Redirect)**: Visiting `/` unauthenticated redirects to `/login` and renders `Login to RetailStore`.
- **PW-FR-002 (Self-Registration & Keycloak Login)**: Anonymous user registers on `/registration` (`POST /api/register` → `200`), then logs in via Keycloak and lands on `/products`.
- **PW-FR-003 (Non-Admin RBAC Enforcement)**: Newly registered `ROLE_USER` does not see `Tenants`, `Reassign Tenant`, or `#createProductBtn`, and receives `403` on `/admin/tenants`, `/admin/tenants/reassign`, and `/inventory`.
- **PW-FR-004 (Admin Tenant Onboarding & Duplicate Check)**: Admin (`retail`) creates a new tenant on `/admin/tenants` (`POST /api/admin/tenants` → `201`) and verifies duplicate submission returns `409`.
- **PW-FR-005 (Admin Product Creation & Bulk Tenant Reassignment)**: Admin creates a product on `/products` (`POST /api/products` → `200`), searches users on `/admin/tenants/reassign` (`QUERY /api/admin/tenants/users` → `200`), checks **Select All**, and bulk-reassigns to `retail` (`PUT /api/admin/tenants/users` → `200`).
- **PW-FR-006 (Order Checkout, Verification & Post-Reassignment Login)**: Admin loads `/cart` and `/orders` (`200`), adds a product to cart, places an order (`POST /api/orders` → `200`), verifies `totalElements > 0` on `/orders`, logs out, and logs back in as the reassigned user verifying `/products` loads (`200`).

# Workflows: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

## 1. Test 1 — `unauthenticated root redirects to login`
1. Navigate to `/`.
2. Assert URL matches `/\/login$/` and `Login to RetailStore` is visible.

## 2. Test 2 — `self-registration, login, and products view`
1. Navigate to `/login` → click `Register here` (`/registration`).
2. Fill unique `pwuser<suffix>` form fields and submit; assert `POST /api/register` returns `200`.
3. Sign in via `loginWithKeycloak(page, username, 'Password@123')`.
4. Assert `Tenants`, `Reassign Tenant`, and `#createProductBtn` are absent.
5. Navigate to `/admin/tenants`, `/admin/tenants/reassign`, and `/inventory`; assert each returns `403`.

## 3. Test 3 — `admin onboarding, product creation, cart/orders, and bulk tenant reassignment`
1. Sign in as admin (`E2E_ADMIN_USER` / `E2E_ADMIN_PASS`).
2. Visit `/cart` and `/orders`; assert `200`.
3. On `/admin/tenants`, submit a unique tenant (`POST /api/admin/tenants` → `201`), then resubmit the same tenant/username and assert `409`.
4. On `/products`, create a unique product (`POST /api/products` → `200`).
5. On `/admin/tenants/reassign`, search for the created `tenantUser` (`QUERY /api/admin/tenants/users` → `200`), check `#selectAllUsers`, enter `retail`, and submit (`PUT /api/admin/tenants/users` → `200`).
6. On `/products`, click `Add to Cart`; on `/cart`, click `Place Order` (`POST /api/orders` → `200`); on `/orders`, verify `GET /api/orders` returns `200` with `totalElements > 0`.
7. Click `Logout`, sign in as `tenantUser`, and verify `/products` returns `200`.

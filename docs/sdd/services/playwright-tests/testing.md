# Testing & Verification Inventory: Playwright E2E Suite

- **Module**: `playwright-tests` (`PW`)
- **Document Status**: `Draft`

---

| Spec File | Test Case | Primary Assertions |
| :--- | :--- | :--- |
| `tests/retailstore.spec.ts` | `unauthenticated root redirects to login` | URL matches `/\/login$/`, `Login to RetailStore` visible |
| `tests/retailstore.spec.ts` | `self-registration, login, and products view` | `POST /api/register` `200`, Keycloak login, hidden admin UI, `403` on `/admin/tenants`, `/admin/tenants/reassign`, `/inventory` |
| `tests/retailstore.spec.ts` | `admin onboarding, product creation, cart/orders, and bulk tenant reassignment` | `/cart` & `/orders` `200`, onboarding `201` & duplicate `409`, product create `200`, search `200`, bulk reassign `200`, order create `200` & list `200` (`totalElements > 0`), re-login `200` |

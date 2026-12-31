# API & View Contracts: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Public Routes (`SecurityConstants.PUBLIC_URLS`)
- `GET /` — Redirects to `/products` when authenticated, or `/login` when unauthenticated.
- `GET /login` — Login page (`login.html`).
- `GET /registration` — Self-registration page (`registration.html`).
- `POST /api/register` — Registers a user in Keycloak under `default` tenant and creates the customer in `payment-service` using `client_credentials` (`retailstore-webapp-client`). Returns `200 OK` (`409` on duplicate, `400`/`401` trigger immutable-ID compensation).
- Static assets (`/js/**`, `/css/**`, `/images/**`, `/webjars/**`) and `/actuator/health/**`, `/actuator/info`.

---

## 2. Authenticated View Routes
| Method | Path | Auth | View | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/products` | Authenticated | `products` | Shows Create Product form only for `ROLE_ADMIN`. |
| `GET` | `/cart` | Authenticated | `cart` | Session-backed shopping cart. |
| `GET` | `/orders` | Authenticated | `orders` | Lists current customer's orders. |
| `GET` | `/inventory` | `ROLE_ADMIN` | `inventory` | `403` for non-admin. |
| `GET` | `/admin/tenants` | `ROLE_ADMIN` | `tenants` | Tenant onboarding form only. |
| `GET` | `/admin/tenants/reassign` | `ROLE_ADMIN` | `reassign-tenant` | Search users, Select All, bulk reassign. |

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:78dfb0afb2fe94b84109c1b9ac566f4ac70729c31792d8ae37e475f3a773d6a4 -->

## 3. Authenticated REST Routes
| Method | Path | Auth | Downstream / Action | Status Codes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/products?limit=10&cursor=` | Authenticated | `CatalogServiceClient.getProducts` (cursor pagination) | `200`, `400` |
| `POST` | `/api/products` | `ROLE_ADMIN` | `CatalogServiceClient.createProduct` with `failIfExists=true` | `200`, `400`, `403`, `409` |
| `GET/POST/DELETE` | `/api/cart` | Authenticated | Session `CartService` | `200` (GET/POST), `204` (DELETE), `400` (invalid POST), `409` (stale POST/DELETE) |
| `GET` | `/api/orders` | Authenticated | `CustomerServiceClient` + `OrderServiceClient` | `200`, `404` |
| `POST` | `/api/orders` | Authenticated | `OrderService.createOrder` | `200`, `400` |
| `GET/PUT` | `/api/inventory/**` | `ROLE_ADMIN` | `InventoryServiceClient` | `200`, `403` |
| `POST` | `/api/admin/tenants` | `ROLE_ADMIN` | `UserRegistrationService.onboardTenant` | `201`, `400`, `401`, `403`, `409` |
| `QUERY` | `/api/admin/tenants/users?query=&page=0&size=50` | `ROLE_ADMIN` | `UserRegistrationService.searchUsers` | `200`, `400` (offset exceeds the integer limit), `403` |
| `PUT` | `/api/admin/tenants/users/{username}` | `ROLE_ADMIN` | `UserRegistrationService.reassignUserTenant` | `200`, `403`, `404` |
| `PUT` | `/api/admin/tenants/users` | `ROLE_ADMIN` | `UserRegistrationService.reassignUsersTenant` | `200`, `207`, `403` |

<!-- /coderabbit-ai-generated:v1 -->

---

## 4. Error Model (`RestExceptionHandler`)
Errors handled by `RestExceptionHandler` return RFC 7807 `ProblemDetail` with `title`, `status`, `detail`, `type`, `timestamp`, and (for validation failures) `errors: string[]`.

Stale cart updates and deletes are an exception to this format: the cart controller bypasses `RestExceptionHandler` and returns HTTP `409 Conflict` with the plain string `Stale cart data`.

- `MethodArgumentNotValidException` / `ConstraintViolationException` → `400 Bad Request`
- `UserAlreadyExistsException` → `409 Conflict`
- `ResponseStatusException` → preserves HTTP status (e.g., `404 Not Found`, `409 Conflict`)
- `HttpClientErrorException` / `HttpServerErrorException` → preserves downstream status
- `AccessDeniedException` → `403 Forbidden`

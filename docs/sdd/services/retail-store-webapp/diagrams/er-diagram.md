# ER Diagram: Retail Store Webapp

**N/A** — `retail-store-webapp` is a BFF with no relational database or Liquibase migrations. Shopping cart state (`CartState`, `CartItem`, `CartService`) is stored in HTTP session state; all domain persistence is delegated via `api-gateway` to downstream services and Keycloak.

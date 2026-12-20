# Operations: Retail Store Webapp

- **Service**: `retail-store-webapp` (`WEB`)
- **Document Status**: `Draft`

---

## 1. Key Configuration (`application.properties`)
- `OAUTH2_SERVER_URL` (default: `http://localhost:9191`)
- `REALM_URL=${OAUTH2_SERVER_URL}/realms/retailstore`
- `OAUTH2_CLIENT_SECRET` (default: `demo-throwaway-oauth-secret`)
- `keycloak.realm=retailstore`, `keycloak.admin-client-id=admin-cli`, `keycloak.admin-username`, `keycloak.admin-password`
- `app.multitenancy.default-tenant=default`
- `server.request.header.forwarded.strategy=framework`
- `spring.threads.virtual.enabled=true`

## 2. Local & CI Startup
- Backend stack: `docker compose -f retail-store-webapp/docker/docker-compose.yml up -d`
- Start webapp: `./mvnw -pl retail-store-webapp spring-boot:run`
- Health endpoint: `GET /actuator/health` (public)
- Metrics/Prometheus: `/actuator/prometheus`, `/actuator/metrics/**` (requires `ROLE_OPERATOR`)

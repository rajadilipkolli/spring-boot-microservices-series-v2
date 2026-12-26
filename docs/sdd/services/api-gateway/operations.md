# Operations: API Gateway

- **Default Port**: `8765`
- **Actuator Endpoints**: `health`, `info`, `metrics`, `prometheus` (publicly reachable at `/actuator/**` and `/*-service/actuator/health/**`, `/*-service/actuator/info` only in the JWT-enabled chain or when `app.security.permit-all-when-unconfigured=true`; in the default no-decoder chain, only `GET` liveness and readiness probes are permitted and `/actuator/health` is denied).
- **Configuration**: `src/main/resources/application.yml`, `logback-spring.xml`, `GatewayProperties`, `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
- **Dependencies Required at Runtime**: Redis (for `order-service` rate limiting), OIDC/Keycloak JWK endpoint (when JWT auth is enabled), and downstream services.
- **Metrics**: `GatewayMetrics` exports custom gateway metrics alongside Spring Cloud Gateway / Micrometer metrics.

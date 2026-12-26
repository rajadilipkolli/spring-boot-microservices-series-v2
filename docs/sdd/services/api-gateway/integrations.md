# Integrations: API Gateway

| Target | Protocol | Purpose | Key Classes |
| :--- | :--- | :--- | :--- |
| `catalog-service` | HTTP (WebFlux / WebClient) | Product catalog routing (`GET` retry) and mock generation step. | `ApiGatewayConfiguration`, `MicroserviceClient` |
| `inventory-service` | HTTP (WebFlux / WebClient) | Inventory routing (circuit breaker + fallback) and mock generation step. | `CircuitBreakerConfiguration`, `GatewayInventoryFallback` |
| `order-service` | HTTP (WebFlux / WebClient) | Order routing (Redis rate limiter) and mock generation step. | `RateLimiterConfiguration`, `MicroserviceClient` |
| `payment-service` | HTTP (WebFlux / WebClient) | Payment and customer routing with `TokenRelay=`. | `ApiGatewayConfiguration` |
| Keycloak / OIDC Issuer | JWT / JWK Set | OAuth2 Resource Server token validation. | `GatewaySecurityAutoConfiguration` |
| Redis | Redis protocol | Distributed rate-limit token buckets for `/order-service/**`. | `RateLimiterConfiguration` |

# 🧪 End-to-End (E2E) Test Suite (`e2e-tests`)

This module provides end-to-end integration tests for the **Spring Boot Microservices Series V2** platform. It validates the deployed system as a black box through the **API Gateway** and **Keycloak**.

---

## 🛠️ Tech Stack & Key Technologies

- **Java**: Java 25
- **Spring Boot**: 4.2.1 (`spring-boot-starter-parent`)
- **HTTP Testing Framework**: REST Assured 7.0.1 (`io.rest-assured:rest-assured` + `io.rest-assured:json-path-gpath`)
- **Assertions & Execution**: JUnit Jupiter & AssertJ
- **Security Validation**: OAuth2 / OIDC token exchange against Keycloak

---

## 📋 Test Coverage

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:506995d7e20dabe255e2d4ce48dbec4fc7c8aa529c6fedb624aa0ce1a31f853e -->

1. **Service Health Checks (`ActuatorHealthE2ETest`)**:
   - Validates `/actuator/health` on `api-gateway` and downstream services (`catalog-service`, `inventory-service`, `order-service`, `payment-service`) via the API Gateway.
2. **Catalog & Inventory Flow (`CatalogAndInventoryE2ETest`)**:
   - Product creation, inventory updates, and cross-service inventory queries via catalog service (`?fetchInStock=true`).
3. **Order Fulfillment Saga (`OrderSagaFulfillmentE2ETest`)**:
   - **Happy Path**: Creates order $\to$ awaits Kafka Streams Saga transition to `CONFIRMED` $\to$ verifies customer fund deduction in payment service.
   - **Rollback (Insufficient Stock)**: Submits order exceeding stock $\to$ awaits Saga transition to `ROLLBACK`/`REJECTED`.
   - **Rollback (Insufficient Funds)**: Submits order exceeding balance $\to$ awaits Saga transition to `ROLLBACK`/`REJECTED`.
4. **Security & Identity (`KeycloakSecurityE2ETest`)**:
   - Validates OAuth2 token acquisition (ROPC & client credentials flows), realm OpenID configuration, and token exchange.
5. **Retail Store WebApp APIs & Authentication (`RetailStoreWebappAuthE2ETest`)**:
   - Validates that downstream APIs consumed by `retail-store-webapp` (Catalog, Inventory, Payment/Customer, Order) are functioning with OAuth2 Bearer token authentication via API Gateway.
6. **Resilience & Fallbacks (`ResilienceE2ETest`)**:
   - Validates Gateway fallback routing and circuit breaker behavior.
7. **Gateway Documentation & Operational Endpoints (`GatewayDocumentationE2ETest`)**:
   - Validates `/v3/api-docs`, `/actuator/metrics`, and `/actuator/prometheus` on the API Gateway.
8. **Gateway Observability & Tracing (`GatewayObservabilityE2ETest`)**:
   - Checks that the gateway adds `X-Trace-Id` to responses and echoes a client supplied ID in the error response header. It compares the downstream error body’s `traceId` only when the field is present, so a passing test does not guarantee downstream propagation.
9. **Gateway Orchestration (`GatewayOrchestrationE2ETest`)**:
   - Validates `POST /api/v1/generate` cross-service sample data orchestration and `batchSize` validation.
10. **Kubernetes Gateway Routes (`KubernetesGatewayRoutesE2ETest`)**:
    - Validates `webapp.url` root responses and `jobrunr.url` Basic Auth enforcement when configured.
11. **Pyroscope Continuous Profiling (`PyroscopeObservabilityE2ETest`)**:
    - Validates Pyroscope `/ready` and `LabelValues` when `pyroscope.url` / `PYROSCOPE_URL` is configured.

<!-- /coderabbit-ai-generated:v1 -->

---

## 🚀 Running the Tests

### 1. Prerequisites
Ensure the microservices stack is running (via Docker Compose or Kubernetes Kind cluster):
```bash
docker compose -f deployment/docker-compose.yml up -d
```

### 2. Execute Tests Locally
From the project root:
```bash
# Run all E2E tests
./mvnw test -pl e2e-tests -DskipE2E=false
```
*(On Windows Command Prompt or PowerShell: `mvnw.cmd test -pl e2e-tests -DskipE2E=false`)*

Or from within the `e2e-tests` directory:
```bash
cd e2e-tests
../mvnw test -DskipE2E=false
```

### 3. Execute Against Custom Host / Kubernetes Gateway
Override target URLs using system properties:
```bash
./mvnw test -pl e2e-tests -DskipE2E=false \
  -Dbase.url=http://api.retailstore.local \
  -Dkeycloak.url=http://keycloak.local \
  -Dwebapp.url=http://retailstore.local \
  -Djobrunr.url=http://jobrunr.local/dashboard
```

### 4. Configuration Properties & Environment Variables

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cb258a2ae274a18c53b326f258feb19db47001e0c5591e6dae29796a1555da93 -->

| Property | Environment Variable | Default Value | Description |
| :--- | :--- | :--- | :--- |
| `base.url` | `BASE_URL` | `http://localhost:8765` | Target URL of API Gateway / Gateway API route |
| `keycloak.url` | `KEYCLOAK_URL` | `http://localhost:9191` | Keycloak server URL |
| `webapp.url` | `WEBAPP_URL` | *(none / null)* | Retail Store WebApp URL; the webapp route check in `KubernetesGatewayRoutesE2ETest` skips when unset |
| `jobrunr.url` | `JOBRUNR_URL` | *(none / null)* | Optional JobRunr Dashboard URL |
| `jobrunr.username` | `JOBRUNR_USERNAME` | `admin` | Optional JobRunr Basic Auth username |
| `jobrunr.password` | `JOBRUNR_PASSWORD` | `admin` | Optional JobRunr Basic Auth password |
| `pyroscope.url` | `PYROSCOPE_URL` | *(none / null)* | Optional Pyroscope URL (enables `PyroscopeObservabilityE2ETest`) |
| `keycloak.client.secret` | `TF_VAR_webapp_client_secret` | `demo-throwaway-oauth-secret` | Keycloak OAuth2 client secret |
| `keycloak.password` | `KEYCLOAK_RETAIL_PASSWORD` | `demo-throwaway-retail-pass` | Keycloak `retail` user password |
| `keycloak.raja.password` | `KEYCLOAK_RAJA_PASSWORD` | `demo-throwaway-raja-pass` | Keycloak `raja` user password (used by `OrderSagaFulfillmentE2ETest`) |
| `e2e.warmup.enabled` | *(none)* | `true` | Enable one-time gateway health wait and `/api/v1/generate` warm-up in `E2EConfig` |
| `skipE2E` | *(none)* | `true` | Set `-DskipE2E=false` to execute E2E tests (skipped by default in regular builds) |

<!-- /coderabbit-ai-generated:v1 -->

The Bash Kubernetes runners load credentials from Kubernetes Secrets when no
environment override is set, then export `TF_VAR_webapp_client_secret` and
`KEYCLOAK_RETAIL_PASSWORD` for the test JVM. Keep credentials out of Maven command
arguments.

The Kubernetes runners (`deploy.sh ci` and `run-k8s-e2e-local.sh`) test against HTTP Gateway endpoints. If custom TLS is configured, `e2e.trustStore`, `e2e.trustStoreType`, and `e2e.trustStorePassword` can be passed to Maven for custom truststores.

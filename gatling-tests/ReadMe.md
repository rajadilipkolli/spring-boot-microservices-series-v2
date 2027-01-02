# Gatling Performance Tests Suite (`gatling-tests`)

This module contains a **Gatling performance testing suite** designed for high-concurrency load and resilience validation of the Spring Boot microservices architecture.

---

## 🛠️ Tech Stack & Key Technologies

- **Java**: Java 25
- **Gatling**: 3.17.0 (`io.gatling.highcharts:gatling-charts-highcharts`)
- **Gatling Maven Plugin**: 4.23.0 (`io.gatling:gatling-maven-plugin`)
- **Code Style**: Spotless 3.12.0 with Google Java Format (AOSP style)

---

## 📋 Overview

The test suite uses a **three-phase injection profile** (Ramp-up, Steady-state, Ramp-down). All pre-flight health checks, the 30-second service warm-up loop (`WARMUP_SECONDS=30`), and the `/api/v1/generate` warm-up request are handled by the `run-tests.sh` orchestration script before Gatling starts, ensuring a stable environment for performance measurements.

---

## ⚙️ Prerequisites

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:df0c2c5b52bb05d884511e53685222399e9daaefed4bed8722c4e6439328e522 -->

1. **Microservices Environment**: Ensure all services (Catalog, Inventory, Order, Payment) and the API Gateway are running (e.g. via `docker compose -f deployment/docker-compose.yml up -d`, or `deployment/docker-compose-tools.yml` for the full Grafana/Prometheus/Tempo/Loki/Pyroscope stack used in CircleCI).
2. **API Gateway**: Must be accessible at `http://localhost:8765` (default).
3. **Java 25**: Required for Gatling and the microservices stack.
4. **Maven Wrapper**: Use `./mvnw` (Linux/macOS) or `mvnw.cmd` (Windows).
5. **Keycloak**: Load simulations sign in as the seeded `raja` (`default` tenant) and `retail` (`retail` tenant) users in the `retailstore`
   realm through the `retailstore-webapp` client, plus up to 10 pre-flight registered users (`WEBAPP_URL`, default: `http://localhost:8080`). For local Compose, provision the realm with
   `docker compose -f deployment/docker-compose.yml up terraform` from the project root.
   The Bash runner provisions it automatically in GitHub Actions when `KEYCLOAK_URL` is unset.
   Set `KEYCLOAK_URL` to use a realm already provisioned at a different URL (default:
   `http://localhost:9191`). Set `OAUTH2_CLIENT_SECRET` if the client uses a secret other
   than the Compose demo default. Set `RAJA_PASSWORD` or `RETAIL_PASSWORD` if the seed user passwords differ from
   the Compose demo defaults. The health check simulation does not require a token.
   For `run-tests.sh` warm-up, also export `TF_VAR_webapp_client_secret` with the same value as `OAUTH2_CLIENT_SECRET` and
   `KEYCLOAK_RETAIL_PASSWORD` with the same value as `RETAIL_PASSWORD` when overriding those credentials.
   If the warm-up seed request fails, the runner warns and continues with the tests.

<!-- /coderabbit-ai-generated:v1 -->

---

## 📊 Available Simulations

| Simulation | Description | Use Case |
| :--- | :--- | :--- |
| `CreateProductSimulation` | Single-user end-to-end workflow validation | Verifies core business logic: Create Product $\to$ Get Product $\to$ Update Inventory $\to$ Place Order. |
| `StressTestSimulation` | High-load multi-path user journey testing | Simulates realistic user behavior including browsing, searching, and purchasing under heavy load. |
| `ResilienceTestSimulation` | Service resilience and error handling | Tests how the system handles invalid data and high concurrency on shared resources. |
| `ApiGatewayResilienceSimulation` | Gateway-level resilience patterns | Specifically targets rate limiting and circuit breaker behavior at the API Gateway level. |
| `ServiceHealthCheckSimulation` | Automated health check probe simulation | Validates health endpoint response times and availability across all services under load. |

---

## ⏱️ Load Profiles

All simulations follow a standard three-phase load pattern to provide reliable and repeatable metrics:

1. **Ramp-up Phase**: Gradually increases user injection from 0 to the target rate over a specified duration (default: 15-60s). This allows the JVM and connection pools to warm up.
2. **Steady-state Phase**: Maintains a constant load for a fixed duration (default: 2-10m) to measure sustained performance and stability.
3. **Ramp-down Phase**: Gradually reduces the load to 0, allowing for clean termination and final metric collection.

---

## ⚙️ Configuration Properties

The following properties can be customized via Maven system properties. Note that the **runner script** (`run-tests.sh`) provides its own high-load defaults, which override the baseline defaults defined in the Java code.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2f3f0699a3613e3fb7d80965537fd488eaa975daaa980b5a143255257fa715f1 -->

| Property | Description | Script Default | Simulation Default |
| :--- | :--- | :--- | :--- |
| `baseUrl` | Base URL for the API Gateway | `http://localhost:8765` | `http://localhost:8765` |
| `constantUsers` | Target users per second during steady-state | `40` (`run-tests.sh`) | `10` |
| `rampDuration` | Duration of ramp-up phase (seconds) | `30` (`standard`) | `30` |
| `testDuration` | Duration of steady-state phase (seconds) | `300` | `60` |
| `burstUsersPerSec` | Target rate for API Gateway tests | `40` (`run-tests.sh`) | `30` |

<!-- /coderabbit-ai-generated:v1 -->

---

## 🎯 SLA Thresholds & Baseline Regression Checks

- **SLA Defaults (`src/test/resources/application.conf`)**:
  - Standard thresholds (`SLA_MEAN_MS=5000`, `SLA_P95_MS=5000`, `SLA_P99_MS=20000`, `SLA_MAX_ERROR_PERCENT=5.0`, `SLA_MIN_SUCCESS_PERCENT=95.0`).
  - Stress thresholds (`SLA_STRESS_MEAN_MS=1500`, `SLA_STRESS_P95_MS=3500`, `SLA_STRESS_P99_MS=5000`).
  - Resilience & gateway thresholds (`SLA_RESILIENCE_P95_MS=3000`, `SLA_GATEWAY_P99_MS=4000`).
- **`StressTestSimulation` Traffic & SLOs**:
  - Default `run-tests.sh` (`standard` profile) runs `StressTestSimulation` (`-P stress`).
  - Product selection for detail and checkout flows queries `/catalog-service/api/catalog?limit=20` directly without calling `updateInventoryChain` on the checkout path (keeping `updateInventoryChain` in the 5% product-creation branch).
  - Global and order-flow SLOs (`Place order`, `Get order status`) enforce `SLA_STRESS_P95_MS` (`3500` ms); catalog, search, product creation/detail, and inventory SLOs enforce `SLA_P95_MS` (`5000` ms).
- **Baseline Regression Check (`scripts/compare-baseline.sh`)**:
  - Compares global and per-operation `mean_ms`, `p95_ms`, and `p99_ms` against `docs/baselines/main-baseline.json` (`run-tests.sh` defaults to `15%` and accepts a `THRESHOLD` override; standalone/CircleCI defaults to `15%`).
  - Applies a `MIN_DELTA_MS` floor (default `100` ms, 4th argument) so a metric fails only when both percentage increase exceeds the threshold and absolute delta exceeds `MIN_DELTA_MS`.
  - Uses `scripts/extract-baseline.py`, which reads `js/stats.json` (Gatling 3.10+) with `index.html` fallback for Gatling 3.13+/3.17.0 reports (CircleCI diagnostics also parse Gatling 3.17.0 `index.html` SLOs directly).

---

## 🚀 Running the Tests

### Using the Shell Scripts (Recommended)

The provided scripts perform automatic pre-flight health checks and test data warm-up before starting Gatling.

#### Windows (Git Bash / WSL):
Run `run-tests.sh` from Git Bash or WSL so the pre-flight health checks and warm-up run before Gatling starts:
```bash
# From the gatling-tests directory
bash ./run-tests.sh

# Quick smoke test (1-2 minutes)
bash ./run-tests.sh -p quick

# Sustained stability test (10+ minutes)
bash ./run-tests.sh -p extended -n 100
```

#### Linux/macOS (Bash):
```bash
chmod +x run-tests.sh

# Run standard profile
./run-tests.sh -p standard

# Run with custom users and duration
./run-tests.sh -n 100 -d 600
```

### Using Maven Directly

From the project root:
```bash
./mvnw -pl gatling-tests clean gatling:test -Dgatling.simulationClass=simulation.StressTestSimulation -DconstantUsers=20
```
*(On Windows Command Prompt or PowerShell: `mvnw.cmd -pl gatling-tests clean gatling:test -Dgatling.simulationClass=simulation.StressTestSimulation -DconstantUsers=20`)*

Or from within the `gatling-tests` directory:
```bash
./mvnw clean gatling:test -Dgatling.simulationClass=simulation.StressTestSimulation -DconstantUsers=20
```

---

## 🔍 Troubleshooting

### Pre-flight Health Checks Failed
If the runner scripts abort, check if the services are healthy at the actuator endpoints:
- **API Gateway**: `http://localhost:8765/actuator/health`
- **Catalog Service**: `http://localhost:8765/catalog-service/actuator/health`
- **Inventory Service**: `http://localhost:8765/inventory-service/actuator/health`
- **Order Service**: `http://localhost:8765/order-service/actuator/health`
- **Payment Service**: `http://localhost:8765/payment-service/actuator/health`

Common causes:
- Service not registered with Eureka Service Discovery (wait 30-60s after startup).
- Database connection issues (check microservice logs).

### Kafka Warmup Issues
The warm-up `POST /api/v1/generate` call in `run-tests.sh` initializes Kafka topics before Gatling starts. If you see timeouts in the first few requests of a run:
- Ensure the Kafka broker (KRaft mode) container is healthy.
- Increase the `sleep 10` delay after the warm-up call in `run-tests.sh` if Kafka needs additional time to initialize topics.

### High Error Rate (503/504)
During `StressTestSimulation`, 503 (Service Unavailable) or 504 (Gateway Timeout) errors are often intentional indicators of system capacity limits. Check the generated HTML reports in `target/gatling/` for detailed bottleneck metrics.

---
*Note: While Apache JMeter plans are provided in the `jmeter/` directory, **Gatling is the primary load testing tool** for this project and provides the most comprehensive resilience metrics.*


---

## Lessons Learned — 2027-01-01

| # | Issue | Resolution |
| - | ----- | ---------- |
| 1 | **PostgreSQL global row lock (`product_cache_generation`):** `catalog-service`'s `evictProductCache()` ran `UPDATE product_cache_generation SET generation = $1 WHERE id = 1` inside every write transaction (**526.57 ms** avg, **2,039,395 ms** total — **97.5%** of all DB time). | Moved cache generation to atomic Redis `INCR` (`catalog:product:cache:generation`) and removed `ProductCacheGeneration` / `ProductCacheGenerationRepository`. |
| 2 | **PostgreSQL connection exhaustion:** Shared PostgreSQL hit its default `max_connections=100` (`FATAL: sorry, too many clients already`). | Set `max_connections=250`, `shared_buffers=256MB`, and `work_mem=8MB` in `deployment/docker-compose-tools.yml`. |
| 3 | **`api-gateway` memory pressure:** Reached **83.1%** (`1.136 GiB / 1.367 GiB`) of its memory limit under load. | Increased `api-gateway` memory limit to `1536m` (later observed at ~50% utilization). |
| 4 | Cold JVM JIT/GC CPU spikes | Added 30s warm-up & `pg_stat_statements` |
| 5 | Observability VM contention | 15s scrape, 1% OTEL, CPU-only Pyroscope |
| 6 | Missing `orderId` error | Guarded `Get order status` with `doIf` |
| 7 | Checkout `PUT` optimistic lock | Removed `updateInventoryChain` from checkout; `limit=20` |
| 8 | Empty `gatling-ko-summary.txt` | Parse `index.html` SLOs (Gatling 3.17) |
| 9 | Warm-up ran before health checks | Moved to `run-tests.sh`; 2m Pyroscope |
| 10 | `ILIKE` search 5.4ms mean | `pg_trgm` exists (`11-...sql`); low selectivity |

### Impact
- Mean response time dropped **63%** (`1452 ms` → **`532 ms`**).
- Error ratio dropped from `3.38%` → **`1.29%`**.
- All success-ratio SLOs passed (**97.39%–100%**).


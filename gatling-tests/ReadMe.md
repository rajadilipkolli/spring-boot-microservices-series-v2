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

The test suite uses a **three-phase injection profile** (Ramp-up, Steady-state, Ramp-down). All pre-flight health checks and the service warm-up request are handled by the `run-tests.sh` orchestration script before Gatling starts, ensuring a stable environment for performance measurements.

---

## ⚙️ Prerequisites

1. **Microservices Environment**: Ensure all services (Catalog, Inventory, Order, Payment) and the API Gateway are running (e.g. via `docker compose -f deployment/docker-compose.yml up -d`, or `deployment/docker-compose-tools.yml` for the full Grafana/Prometheus/Tempo/Loki/Pyroscope stack used in CircleCI).
2. **API Gateway**: Must be accessible at `http://localhost:8765` (default).
3. **Java 25**: Required for Gatling and the microservices stack.
4. **Maven Wrapper**: Use `./mvnw` (Linux/macOS) or `mvnw.cmd` (Windows).
5. **Keycloak**: Load simulations sign in as the seeded `raja` user in the `retailstore`
   realm through the `retailstore-webapp` client. This user belongs to the default tenant. For local Compose, provision the realm with
   `docker compose -f deployment/docker-compose.yml up terraform` from the project root.
   The Bash runner provisions it automatically in GitHub Actions when `KEYCLOAK_URL` is unset.
   Set `KEYCLOAK_URL` to use a realm already provisioned at a different URL (default:
   `http://localhost:9191`). Set `OAUTH2_CLIENT_SECRET` if the client uses a secret other
   than the Compose demo default. Set `RAJA_PASSWORD` if the seed user password differs from
   the Compose demo default. The health check simulation does not require a token.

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
| `rampDuration` | Duration of ramp-up phase (seconds) | `30` | `30` |
| `testDuration` | Duration of steady-state phase (seconds) | `300` | `60` |
| `burstUsersPerSec` | Target rate for API Gateway tests | `50` | `30` |

<!-- /coderabbit-ai-generated:v1 -->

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
| 4 | **Cold JVM JIT/GC overhead:** Pyroscope CPU flamegraphs showed **61–69%** of CPU spent in `C2Compiler::compile_method` and `VMThread` (GC) rather than business logic. | Added a **30s warm-up loop** (`catalog`, `inventory`, `order`, `payment`, via `api-gateway`) and `CREATE EXTENSION IF NOT EXISTS pg_stat_statements;` before `./run-tests.sh`. |
| 5 | **Observability & CI VM contention:** `2s` Prometheus scraping, allocation/lock profiling in Pyroscope, `10%` OTEL trace sampling, `INFO` logging (460 MB written to Loki), and unused UI containers (`pgadmin4`, `kafdrop`) competed for CPU/disk I/O on CircleCI's free-tier VM. | Tuned CircleCI `gatling-tests`: `15s` Prometheus scrape interval, `1%` OTEL trace sampling, CPU-only Pyroscope (`itimer`, alloc/lock disabled via env vars), `LOGGING_LEVEL_ROOT=WARN`, and `pgadmin4`/`kafdrop` behind `profiles: ["debug-ui"]`. |
| 6 | **Cascading Gatling session error:** `Get order status` threw `No attribute named 'orderId' is defined` whenever `Place order` failed to return `201`. | Guarded `Get order status` in `ScenarioBuilders.java` with `.doIf(session -> session.contains("orderId")).then(...)`. |
| 7 | **CircleCI diagnostics timing:** `Collect and zip Docker diagnostics on failure` ran *after* `Tear down services`, producing empty logs. | Moved `Collect and zip Docker diagnostics on failure` **before** `Tear down services`, added `docker stats`, `pg-stats.txt`, `gatling-ko-summary.txt`, and observability logs, and fixed the Pyroscope `2.5.1` flamegraph parser (`flamegraph` key + `int(...)` casts). |

### Impact
- Mean response time dropped **63%** (`1452 ms` → **`532 ms`**).
- Error ratio dropped from `3.38%` → **`1.29%`**.
- All success-ratio SLOs passed (**97.39%–100%**).


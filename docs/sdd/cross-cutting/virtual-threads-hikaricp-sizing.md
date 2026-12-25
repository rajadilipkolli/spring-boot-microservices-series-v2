# Virtual Threads & HikariCP Pool Sizing Guidelines

## 1. Current Baseline
- **Java**: `25` (includes JEP 491 — `synchronized` monitors no longer pin carrier threads; `ScopedValue` is used in `common` for tenant context propagation instead of `ThreadLocal`).
- **Spring Boot**: `spring.threads.virtual.enabled=true` is enabled across all servlet-based services (`order-service`, `payment-service`, `inventory-service`, `catalog-service`, `retail-store-webapp`, `config-server`, `service-registry`) and centralized in `config-server/src/main/resources/config-repository/application.yml`.
- **Pinning Audit**: Zero `synchronized` blocks in `src/main/java` across `order-service`, `payment-service`, `inventory-service`, and `retail-store-webapp`.

## 2. Why Pool Sizing Matters with Virtual Threads
Virtual Threads make **concurrency cheap**, which means thousands of requests can wait concurrently on I/O without exhausting OS threads. They do **not** increase database connection capacity. Over-sizing HikariCP causes lock contention, context-switching, and memory pressure on PostgreSQL (CNPG).

## 3. Recommended HikariCP Sizing Formula
Use the PostgreSQL-aligned formula per service instance (bounded by your CNPG `max_connections` budget across all replicas):

```text
maximumPoolSize ≈ (core_count * 2) + effective_spindle_count
```

For containerized cloud-native microservices with SSD storage:
- **Start small**: `maximumPoolSize: 10–20` per pod (matching [ADR-003](../../adr/ADR-003-PostgreSQL-Persistence-And-CNPG.md)).
- **Total cluster budget**: `(sum of maximumPoolSize across all pods) < (PostgreSQL max_connections - reserved_superuser_and_monitoring_connections)`.
- **Keep `minimumIdle` close to `maximumPoolSize`** (or equal) for predictable tail latency under bursty Virtual Thread traffic.
- **Set explicit `connectionTimeout`**: e.g. `3000–5000ms` so virtual threads fail fast under saturation instead of queuing indefinitely behind `30000ms` defaults.

## 4. Recommended Configuration Template
```yaml
spring:
  threads:
    virtual:
      enabled: true
  datasource:
    hikari:
      maximum-pool-size: 15
      minimum-idle: 10
      connection-timeout: 5000
      max-lifetime: 1800000
      keepalive-time: 300000
```

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fc0a6cecdf62fd5a15772bd3d812aa01b1f4f03f6ac6a3e9b8f847b31d6fea2e -->

## 5. Observability & Tuning Signals
With the default Compose stack, open [Grafana Explore](http://localhost:3000/explore) and query the metrics below. The tools stack (`deployment/docker-compose-tools.yml`) provisions the [Spring Boot 4.1 Statistics dashboard](http://localhost:3000/d/spring_boot_34/spring-boot-4-1-statistics) with a **HikariCP Statistics** section.

Monitor these Micrometer metrics:
- `hikaricp_connections_active` — sustained near `maximumPoolSize` indicates DB bottleneck or long transactions.
- `hikaricp_connections_pending` — growing pending count means virtual threads are waiting for connections; shorten transactions before increasing pool size.
- `hikaricp_connections_acquire_seconds` — p99 spike signals contention.

<!-- /coderabbit-ai-generated:v1 -->

## 6. Anti-Patterns to Avoid
- **Do not** set `maximumPoolSize` to match HTTP concurrency or virtual thread count (e.g. 200+).
- **Do not** hold JDBC connections across external HTTP/Kafka calls (rely on transactional outbox and short `@Transactional` boundaries).
- **Do not** rely on `ThreadLocal` for request/tenant state; use `ScopedValue`.

# Service Level Objectives (SLOs)

This document defines the authoritative SLIs, SLOs, and error budgets for the Spring Boot Microservices Series V2 platform.

## Summary Matrix

| Service | SLI Type | Objective (30d) | Error Budget (30d) | Latency Target | Primary Runbook |
| --- | --- | --- | --- | --- | --- |
| `order-service` | Availability | 99.9% | 0.1% of eligible requests | — | [service-down.md](../runbooks/service-down.md) |
| `order-service` | Latency | 95% of requests < 350ms | 5% of requests | P95 < 350ms, P99 < 500ms | [high-latency.md](../runbooks/high-latency.md) |
| `catalog-service` | Availability | 99.9% | 0.1% of eligible requests | — | [service-down.md](../runbooks/service-down.md) |
| `catalog-service` | Latency | 95% of requests < 250ms | 5% of requests | P95 < 250ms | [high-latency.md](../runbooks/high-latency.md) |
| `inventory-service` | Availability | 99.9% | 0.1% of eligible requests | — | [service-down.md](../runbooks/service-down.md) |
| `inventory-service` | Latency | 95% of requests < 300ms | 5% of requests | P95 < 300ms | [high-latency.md](../runbooks/high-latency.md) |
| `payment-service` | Availability | 99.95% | 0.05% of eligible requests | — | [payment-failure.md](../runbooks/payment-failure.md) |
| `payment-service` | Latency | 95% of requests < 500ms | 5% of requests | P95 < 500ms | [high-latency.md](../runbooks/high-latency.md) |

## SLI Definitions (PromQL)

### Availability SLI
Availability is the fraction of eligible application requests that succeed.
Exclude Actuator routes and application routes under `/api/admin` from both sides. Count 2xx,
3xx, and the expected client or business outcomes 400, 401, 403, 404, 409, and 422
as successes. Only count those 4xx outcomes as successes after the application
completes validation or authorization. All other statuses are failures,
including 408, 425, and 429.

The HTTP timer has status and URI labels but does not distinguish how an
allowlisted status was produced. The queries and alerts therefore use that
status list as a proxy for expected outcomes after validation or authorization.

Subtract the query result from 1 for 30-day availability. To calculate budget
consumption, divide the failed-request fraction by the service’s budget from
the table. A result of 1 means the full budget was used.
The query weights each request equally and returns no usable ratio without
eligible traffic. Wait for a full window of data before evaluating the freeze.

```promql
(sum by (job) (increase(http_server_requests_seconds_count{job=~".*(order|catalog|inventory|payment)-service",uri!~".*/(actuator|api/admin)(/.*)?",status!~"2..|3..|400|401|403|404|409|422"}[30d]))
  or (0 * sum by (job) (increase(http_server_requests_seconds_count{job=~".*(order|catalog|inventory|payment)-service",uri!~".*/(actuator|api/admin)(/.*)?"}[30d]))))
/ sum by (job) (increase(http_server_requests_seconds_count{job=~".*(order|catalog|inventory|payment)-service",uri!~".*/(actuator|api/admin)(/.*)?"}[30d]))
```

For diagnosis, query `1 - sli:http_error:ratio_rate5m` in Compose, or use the
same formula with each `increase(...[30d])` replaced by `rate(...[5m])`.

### Latency SLI

P95 for the 30-day window uses the histogram counts accumulated across the
window. For diagnosis use `sli:http_latency_p95:seconds_5m` in Compose, or
replace `increase(...[30d])` with `rate(...[5m])`.

```promql
histogram_quantile(
  0.95,
  sum by (le, job) (increase(http_server_requests_seconds_bucket[30d]))
)
```

Compose and the Kubernetes observability overlay retain Prometheus data for 35
days. Size storage for the deployment’s ingestion rate.

## Multi-Window Multi-Burn-Rate (MWMBR) Alerting

Implemented in [`deployment/config/prometheus/config/slo-rules.yml`](../../deployment/config/prometheus/config/slo-rules.yml):

| Alert | Severity | Short Window | Long Window | Burn Rate | Error Budget Consumed |
| --- | --- | --- | --- | --- | --- |
| `ErrorBudgetBurnCritical` | `critical` (page) | `5m` | `1h` | `14.4x` | 2% in 1h |
| `ErrorBudgetBurnHigh` | `critical` (page) | `30m` | `6h` | `6x` | 5% in 6h |
| `ErrorBudgetBurnWarning` | `warning` (ticket) | `6h` | `3d` | `3x` | 30% in 3d |

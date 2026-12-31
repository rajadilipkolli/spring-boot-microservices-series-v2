# Service Level Objectives (SLOs)

This document defines the authoritative SLIs, SLOs, and error budgets for the Spring Boot Microservices Series V2 platform.

## Summary Matrix

| Service | SLI Type | Objective (30d) | Error Budget (30d) | Latency Target | Primary Runbook |
| --- | --- | --- | --- | --- | --- |
| `order-service` | Availability | 99.9% | 43.2 min | — | [service-down.md](../runbooks/service-down.md) |
| `order-service` | Latency | 95% of requests < 350ms | 5% of requests | P95 < 350ms, P99 < 500ms | [high-latency.md](../runbooks/high-latency.md) |
| `catalog-service` | Availability | 99.9% | 43.2 min | — | [service-down.md](../runbooks/service-down.md) |
| `catalog-service` | Latency | 95% of requests < 250ms | 5% of requests | P95 < 250ms | [high-latency.md](../runbooks/high-latency.md) |
| `inventory-service` | Availability | 99.9% | 43.2 min | — | [service-down.md](../runbooks/service-down.md) |
| `inventory-service` | Latency | 95% of requests < 300ms | 5% of requests | P95 < 300ms | [high-latency.md](../runbooks/high-latency.md) |
| `payment-service` | Availability | 99.95% | 21.6 min | — | [payment-failure.md](../runbooks/payment-failure.md) |
| `payment-service` | Latency | 95% of requests < 500ms | 5% of requests | P95 < 500ms | [high-latency.md](../runbooks/high-latency.md) |

## SLI Definitions (PromQL)

### Availability SLI
Ratio of non-5xx HTTP requests to total HTTP requests:

```promql
1 - (
  sum by (job) (rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
  /
  sum by (job) (rate(http_server_requests_seconds_count[5m]))
)
```

### Latency SLI
P95 request duration computed from HTTP server request histograms:

```promql
histogram_quantile(
  0.95,
  sum by (le, job) (rate(http_server_requests_seconds_bucket[5m]))
)
```

## Multi-Window Multi-Burn-Rate (MWMBR) Alerting

Implemented in [`deployment/config/prometheus/config/slo-rules.yml`](../../deployment/config/prometheus/config/slo-rules.yml):

| Alert | Severity | Short Window | Long Window | Burn Rate | Error Budget Consumed |
| --- | --- | --- | --- | --- | --- |
| `ErrorBudgetBurnCritical` | `critical` (page) | `5m` | `1h` | `14.4x` | 2% in 1h |
| `ErrorBudgetBurnHigh` | `critical` (page) | `30m` | `6h` | `6x` | 5% in 6h |
| `ErrorBudgetBurnWarning` | `warning` (ticket) | `6h` | `3d` | `3x` | 10% in 3d |

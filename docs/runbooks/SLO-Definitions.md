# Service Level Objectives (SLOs) & Error Budgets

This document defines the core Service Level Objectives (SLOs) and corresponding Service Level Indicators (SLIs) for the Retail Store application.

## 1. Availability SLO
See [the platform SLOs](../sre/slos.md#availability-sli) for the authoritative request eligibility rules, service targets, and error budgets.
Measure service-generated 429 responses separately as `429 responses / eligible requests`. Exclude synthetic load-test traffic only with an explicit synthetic-traffic label.

## 2. Latency SLO

- **Target**: 99th percentile (P99) of HTTP requests must complete in < 500ms.
- **SLI**: http_server_requests_seconds bucket metrics.
- **Error Budget**: 1% of requests per month may exceed 500ms.

See [the platform SLOs](../sre/slos.md#latency-sli) for service-specific P95 targets.

## 3. Order Success Rate SLO
- **Target**: 95% of initiated orders complete successfully.
- **SLI**: Ratio of orders_completed_total to orders_created_total.
- **Error Budget**: 5% of orders can fail due to legitimate inventory or payment rejections, or system errors.

## 4. Kafka Consumer Lag SLO
- **Target**: Kafka consumer lag for critical processors (order, payment, inventory) must remain < 1000 messages.
- **SLI**: kafka_consumer_group_lag metrics.
- **Action**: Alerting on this condition triggers investigations into consumer health or KEDA autoscaling limits.

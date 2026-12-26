# Open Questions and Proposals: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Draft`

| ID | Type | Summary | Status | Evidence |
| :--- | :--- | :--- | :--- | :--- |
| `ORD-Q-001` | Config Discrepancy | `application.yml` sets Kafka Streams `commit.interval.ms: 100`, while `KafkaStreamsConfig` programmatically overrides it to `"1000"`. Confirm intended commit interval. | Open | `application.yml`, `KafkaStreamsConfig.java` |
| `ORD-Q-002` | Legacy Comment | `KafkaStreamsConfig#stream` logs `"This might help diagnose Spring Boot 3.4.0 issues"` and prints `paymentStream` to stdout via `Printed.toSysOut()`. Consider removing in production. | Open | `KafkaStreamsConfig.java` |
| `ORD-Q-003` | Hardcoded Defaults | `OrderRetryService` uses a hardcoded 5-minute cutoff and `OrderRetryScheduler` uses a hardcoded `*/1 * * * *` cron; consider externalizing to `ApplicationProperties`. | Open | `OrderRetryService.java`, `OrderRetryScheduler.java` |

# Integrations Specification: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

---

## 1. Kafka Topics & Messaging Topology

Topics are declared in `KafkaConfig#topics()` using constants from `AppConstants`:

| Topic | Direction | Key | Value | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `orders` | Produce (outbox & Kafka Streams) | `orderId` (String) | `OrderDto` (JSON) | Publishes new/retried orders and reconciled saga outcomes (`CONFIRMED`, `REJECTED`, `ROLLBACK`). |
| `payment-orders` | Consume (Kafka Streams) | `orderId` (String) | `OrderDto` (JSON) | Receives payment reservation outcomes from `payment-service`. |
| `stock-orders` | Consume (Kafka Streams) | `orderId` (String) | `OrderDto` (JSON) | Receives inventory reservation outcomes from `inventory-service`. |
| `recovererDLQ` | Produce (DLQ) | raw bytes | raw bytes | Dead-letter topic (`1` partition, `1` replica) for deserialization failures via `RecoveringDeserializationExceptionHandler`. |

---

## 2. Spring Modulith Event Externalization

Configured in `EventExternalizationConfig`:
- Mode: `spring.modulith.events.externalization.mode: outbox`
- Completion mode: `archive` (`event_publication_archive`)
- `republish-outstanding-events-on-restart: true`
- Selects `OrderOutboxEvent` and legacy `OrderDto`, routes both to `orders` keyed by `orderId`, and copies `OrderOutboxEvent#tenantId` into the configured tenant Kafka header.

---

## 3. Kafka Streams Configuration (`KafkaStreamsConfig`)

- `application-id`: `order-service` (`clientId`: `order-service-stream-client`)
- `processing.guarantee`: `exactly_once_v2`
- `num.stream.threads`: `2`, `replicationFactor`: `1`
- `default.timestamp.extractor`: `WallclockTimestampExtractor`
- `statestore.cache.max.bytes`: `10485760` (10 MB)
- `request.timeout.ms`: `60000`, `commit.interval.ms`: `1000` (overrides YAML `100` ms)
- `JoinWindows`: 30 seconds time difference + 30 seconds grace period
- Repartition topics: `payment-orders-by-attempt-tenant` and `stock-orders-by-attempt-tenant`
- Join state store: `order-saga-tenant-join` (named `order-saga-tenant`)

---

## 4. Synchronous HTTP Integrations

### `catalog-service` (`CatalogServiceProxy` / `CatalogService`)
- Port interface: `ProductVerificationPort`
- Client configured via `HttpClientConfig`
- Protected by Resilience4j `@CircuitBreaker(name = "catalog-service", fallbackMethod = "productsExistsDefaultValue")`
- On fallback, returns `ProductVerificationResult(applicationProperties.byPassCircuitBreaker())`

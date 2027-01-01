# Module Overview

`io.github.rajadilipkolli:microservices-common` provides shared utilities and Spring Boot auto-configurations for the microservices in this repository:

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4c3f6687841fd149ea4f411edd73afb2cf8db5d4d1968fdb8320371a31c001f2 -->

- **`com.example.common.web`**: `AbstractServletExceptionHandler` (added in `0.2.26`), `ProblemDetailTraceIdEnricher`, `ReactiveProblemDetailTraceIdEnricher`, and `TraceIdSupport` (auto-configured via `CommonWebAutoConfiguration` / `CommonReactiveWebAutoConfiguration`).
- **`com.example.common.idempotency`**: `@Idempotent`, `IdempotentAspect`, `IdempotencyAutoConfiguration`, and `InMemoryIdempotencyStore` / `JdbcIdempotencyStore` / `RedisIdempotencyStore`.
- **`com.example.common.multitenancy`**: `TenantContext`, `TenantProperties`, `TenantValidator`, and servlet, reactive, Kafka, and JDBC/jOOQ tenant auto-configurations.
- **`com.example.common.kafka.dlt`**: `DltAutoConfiguration`, `DltReprocessor`, `DltRecordLogger`, `DltRecordPayload`, and `DltMetrics`.
- **`com.example.common.logging`**: `@Loggable`, `LoggingAspect`, `LogSanitizer`, and `LogWriter`.
- **`com.example.common.dto`**: Shared `OrderDto`, `ProductDto`, and `PagedResult` records.
- **`com.example.common.security`**: `KeycloakJwtAuthenticationConverter`.
- **`com.example.common.tsid`**: `TsidFactories` and `TsidFactorySupplier`.
- **`com.example.common.config`**: `CommonLoggingAutoConfiguration` and `CommonRuntimeHints` (for GraalVM native image support).

<!-- /coderabbit-ai-generated:v1 -->

# Shared Servlet Exception Handling

Since `0.2.26`, servlet-based services can extend `com.example.common.web.AbstractServletExceptionHandler` from their `@RestControllerAdvice` class to inherit consistent RFC 7807 `ProblemDetail` handling:

- Handles `MethodArgumentNotValidException` (returning `400 Bad Request` with field-level `ApiValidationError` entries sorted by field name), `ConstraintViolationException`, and unexpected `Exception`s.
- Provides `buildProblemDetail(HttpStatus, String, String, URI)` and standard error type URIs (`VALIDATION_ERROR_TYPE`, `NOT_FOUND_ERROR_TYPE`, `CONFLICT_ERROR_TYPE`, `INVALID_REQUEST_ERROR_TYPE`, `SERVICE_UNAVAILABLE_ERROR_TYPE`).

# Using the idempotency store

For JDBC, the consuming application owns provisioning. Include the library resource `schema-processed-messages.sql` as a SQL file in the application's Liquibase changelog (or apply it with your deployment migration tool). Run the migration against the store's data source **before starting consumers or accepting requests**. The runtime user needs SELECT, INSERT, UPDATE and DELETE access. While a row is PROCESSING its result column holds the owner token.

Annotated methods must return String (nullable) or void. A business exception releases the claim; if recording a successful result fails, only the completion write is retried. After retries are exhausted the caller receives an error and the claim remains subject to its original expiry. Reconcile the business outcome before retrying after expiry. Choose a TTL longer than the longest execution and completion retry window.

The default key format and Redis key layout have changed. Before upgrading, quiesce all old writers and wait for outstanding claims and cached results to expire. Do not run both versions against the same workload. Third-party store implementations must implement the owner-token and snapshot API.

In-memory cleanup runs every minute by default. Set `app.idempotency.cleanup-interval` to a positive duration to change it.

# Using the QuickPerf policy from the test JAR

Add `io.github.rajadilipkolli:microservices-common` as a test scoped dependency with
`<type>test-jar</type>` and the version you use for the common library. Declare your
QuickPerf dependencies in the consumer as well: the test JAR does not bring along
the common module's test dependencies.

Copy [SharedQuickPerfConfiguration](src/it/quickperf-consumer/src/test/java/org/quickperf/SharedQuickPerfConfiguration.java)
into your project's `src/test/java/org/quickperf/` directory. It delegates to
`QuickPerfConfiguration` from the JAR. QuickPerf 1.2.0 only scans directories for
`org.quickperf` configuration classes and checks for a directly declared
`SpecifiableGlobalAnnotations` interface. If you already have a local implementation,
use it as the bridge so QuickPerf finds a single provider. Rename it first if it
is also named `org.quickperf.QuickPerfConfiguration`, since that name would hide
the class in the JAR. JUnit extension autodetection is a separate setting.

To verify discovery with a standalone consumer of the packaged test JAR, run from
the repository root:

```bash
./mvnw -f common/pom.xml -DskipTests install
./mvnw -f common/src/it/quickperf-consumer/pom.xml clean test
```

# Running Native Tests

To compile and verify GraalVM native image compatibility:
```bash
./mvnw -B -pl common -PnativeTest test
```

> [!NOTE]
> On Windows platforms using GraalVM CE 25.x, consecutive teardown and initialization of disparate embedded web servers (Netty WebFlux followed immediately by Apache Tomcat within a single native executable process) can trigger cross-arena memory layout conflicts under the Serial GC (`Object with invalid hub type`). To test specific fixtures on Windows:
> ```bash
> ./mvnw -B -pl common -PnativeTest test -Dtest=TsidNativeFixtureTest
> ./mvnw -B -pl common -PnativeTest test -Dtest=LogWriterNativeTest
> ./mvnw -B -pl common -PnativeTest test -Dtest=ServletFixtureTest
> ./mvnw -B -pl common -PnativeTest test -Dtest=ReactiveFixtureTest
> ```
> In GitHub Actions CI (`ubuntu-latest`), all native tests execute and pass end-to-end concurrently.

# Using the idempotency store

For JDBC, the consuming application owns provisioning. Include the library resource `schema-processed-messages.sql` as a SQL file in the application's Liquibase changelog (or apply it with your deployment migration tool). Run the migration against the store's data source **before starting consumers or accepting requests**. The runtime user needs SELECT, INSERT, UPDATE and DELETE access. While a row is PROCESSING its result column holds the owner token.

Annotated methods must return String (nullable) or void. A business exception releases the claim; if recording a successful result fails, only the completion write is retried. After retries are exhausted the caller receives an error and the claim remains subject to its original expiry. Reconcile the business outcome before retrying after expiry. Choose a TTL longer than the longest execution and completion retry window.

The default key format and Redis key layout have changed. Before upgrading, quiesce all old writers and wait for outstanding claims and cached results to expire. Do not run both versions against the same workload. Third-party store implementations must implement the owner-token and snapshot API.

In-memory cleanup runs every minute by default. Set `app.idempotency.cleanup-interval` to a positive duration to change it.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:93f6b44658c22ed4f33503792381c601782a47c053493c1593e40dd73d34a81c -->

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

<!-- /coderabbit-ai-generated:v1 -->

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

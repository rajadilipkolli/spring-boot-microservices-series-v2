# Consumer-Driven Contract Testing Guide (Spring Cloud Contract)

## 1. Convention & Folder Layout
All HTTP and messaging contracts follow a provider-owned directory convention:

```text
<provider-module>/src/test/resources/contracts/<consumer-name>/
  ├── products_list.yml
  ├── orders_create.yml
  └── customers_by_name.yml
```

Initial contracts added for `retail-store-webapp` ↔ `api-gateway`:
- `api-gateway/src/test/resources/contracts/retail-store-webapp/products_list.yml`
- `api-gateway/src/test/resources/contracts/retail-store-webapp/orders_create.yml`
- `api-gateway/src/test/resources/contracts/retail-store-webapp/customers_by_name.yml`
- `api-gateway/src/test/resources/contracts/retail-store-webapp/inventory_list.yml`

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b44d7f1ba46cb552e4c0feb7a635f75e3a730e346449e043ed77b2e609489b96 -->

## 2. Provider Setup (`api-gateway` & Downstream Services)
1. Add `spring-cloud-starter-contract-verifier` (`test` scope) and `spring-cloud-contract-maven-plugin` to the provider's `pom.xml`.
2. Configure the plugin:
   - `testFramework`: `JUNIT5`
   - `testMode`: `WEBTESTCLIENT` (for reactive `api-gateway` and `catalog-service`) or `MOCKMVC` (for servlet `order-service`, `payment-service`, `inventory-service`).
   - `baseClassForTests`: provider's `BaseContractTest`.
3. Create `BaseContractTest` in the provider's `src/test/java/.../contracts/` stubbing external downstream calls (e.g. WireMock) so verifier tests run without live services.
4. Run `./mvnw -pl <provider> install` to execute generated verifier tests and install `<artifactId>-<version>-stubs.jar` into the local Maven repo.

## 3. Consumer Setup (`retail-store-webapp` & `api-gateway`)
1. Add `spring-cloud-starter-contract-stub-runner` (`test` scope) to the consumer's `pom.xml`.
2. Annotate the consumer contract test with:
   ```java
   @AutoConfigureStubRunner(
       ids = "com.example.microservices:api-gateway:+:stubs:0",
       stubsMode = StubRunnerProperties.StubsMode.LOCAL
   )
   ```
3. Point the consumer's REST client / `WebClient` base URL at the dynamic Stub Runner port and verify deserialization, status codes, and required headers (such as `Authorization` for secured endpoints). `POST /order-service/api/orders` supports an optional `Idempotency-Key`; the webapp omits it, so its stub does not require it.

<!-- /coderabbit-ai-generated:v1 -->

## 4. Extending to Downstream Business Services
Repeat steps 2–3 for each downstream provider:
- `catalog-service` (provider) ↔ `api-gateway` (consumer)
- `order-service` (provider) ↔ `api-gateway` (consumer)
- `payment-service` (provider) ↔ `api-gateway` (consumer)
- `inventory-service` (provider) ↔ `api-gateway` (consumer)

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c10c934dc7e1fbc8bf6c8a5b52fb06c8a146dbccd03460af4cfdc8710d69c7f0 -->

## 5. CI Execution Order

Once the providers and consumer are configured as described above, run these commands from the repository root on Ubuntu. Install the provider stubs before the separate consumer invocation so Stub Runner in `LOCAL` mode can resolve them from the local Maven repository.

1. `./mvnw -B -pl catalog-service,order-service,payment-service,inventory-service install -DskipITs -Dtest=Api_gatewayTest -DfailIfNoTests=true`
2. `./mvnw -B -pl api-gateway install -DskipITs -Dtest=Retail_store_webappTest -DfailIfNoTests=true`
3. `./mvnw -B -pl retail-store-webapp test -Dtest=*ContractTest -DfailIfNoTests=true`

See [Contract Inventory & OpenAPI Snapshot Policy](contract-inventory.md) for the complete endpoint scope, explicit exclusions (Actuator, Swagger/OpenAPI, framework/dev UI), and reviewed process for intentional contract or snapshot changes.

> **Note:** Requiring the `Contract Tests` workflow to pass before merging depends on repository branch protection settings in GitHub (**Settings → Branches**). OpenAPI snapshots supplement runtime verification and do not replace contract tests.

The standalone gateway build excludes the generated contract suite by default because it does not install the downstream stubs. Step 2 selects that suite explicitly.

On Windows, use `.\mvnw.cmd` in place of `./mvnw` and pass `-Dtest=*ContractTest` as a single argument.

<!-- /coderabbit-ai-generated:v1 -->

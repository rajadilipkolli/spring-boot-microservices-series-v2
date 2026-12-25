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

## 2. Provider Setup (`api-gateway` & Downstream Services)
1. Add `spring-cloud-starter-contract-verifier` (`test` scope) and `spring-cloud-contract-maven-plugin` to the provider's `pom.xml`.
2. Configure the plugin:
   - `testFramework`: `JUNIT5`
   - `testMode`: `WEBTESTCLIENT` (for reactive `api-gateway` and `catalog-service`) or `MOCKMVC` (for servlet `order-service`, `payment-service`, `inventory-service`).
   - `baseClassForTests`: provider's `BaseContractTest`.
3. Create `BaseContractTest` in the provider's `src/test/java/.../contracts/` stubbing external downstream calls (e.g. WireMock) so verifier tests run without live services.
4. Run `.\mvnw.cmd -pl <provider> verify` to execute generated verifier tests and install `<artifactId>-<version>-stubs.jar` into the local Maven repo.

## 3. Consumer Setup (`retail-store-webapp` & `api-gateway`)
1. Add `spring-cloud-starter-contract-stub-runner` (`test` scope) to the consumer's `pom.xml`.
2. Annotate the consumer contract test with:
   ```java
   @AutoConfigureStubRunner(
       ids = "com.example.microservices:api-gateway:+:stubs:0",
       stubsMode = StubRunnerProperties.StubsMode.LOCAL
   )
   ```
3. Point the consumer's REST client / `WebClient` base URL at the dynamic Stub Runner port and verify deserialization, status codes, and required headers (such as `Idempotency-Key` and `Authorization`).

## 4. Extending to Downstream Business Services
Repeat steps 2–3 for each downstream provider:
- `catalog-service` (provider) ↔ `api-gateway` (consumer)
- `order-service` (provider) ↔ `api-gateway` (consumer)
- `payment-service` (provider) ↔ `api-gateway` (consumer)
- `inventory-service` (provider) ↔ `api-gateway` (consumer)

## 5. CI Execution Order
Always verify providers before consumers so `-stubs.jar` artifacts are up to date:
1. `.\mvnw.cmd -pl catalog-service,order-service,payment-service,inventory-service verify`
2. `.\mvnw.cmd -pl api-gateway verify`
3. `.\mvnw.cmd -pl retail-store-webapp test -Dtest=*ContractTest`

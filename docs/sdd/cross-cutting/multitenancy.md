# Cross-Cutting Specification: Application & Database Multitenancy

**Status:** Draft (Phase 1 — `common` foundation)  
**Scope:** `common` (`microservices-common`), `api-gateway`, `catalog-service`, `inventory-service`, `order-service`, `payment-service`, `retail-store-webapp`  
**Java / Boot Baseline:** Java 25 (`ScopedValue`), Spring Boot 4.2.1

---

## 1. Architectural Decisions

### 1.1 Evaluation of Arconia Multitenancy (`arconia-multitenancy`)
Arconia Multitenancy (`0.32.0`) was evaluated and **not adopted**:
- **Covered by Arconia:** Servlet HTTP tenant resolution (`arconia-multitenancy-web-spring-boot-starter`), `ScopedValue`-backed `TenantContext`, and Database-per-Tenant over plain JDBC (`arconia-multitenancy-data-jdbc`).
- **Gaps for this repository:** No WebFlux/Gateway support (`api-gateway`, `catalog-service`), no R2DBC support (`catalog-service`), no Hibernate/JPA or jOOQ integration (`inventory-service`, `order-service`, `payment-service`), no Kafka header propagation, and no Shared-DB discriminator/RLS support.
- **Decision:** Implement reusable, conditional auto-configured multitenancy primitives in `common` (`com.example.common.multitenancy`), following the same optional-dependency pattern used by `CommonWebAutoConfiguration`, `CommonReactiveWebAutoConfiguration`, `IdempotencyAutoConfiguration`, and `DltAutoConfiguration`.

### 1.2 Database Isolation Strategy
- **Chosen Strategy:** **Shared Database + Discriminator (`tenant_id` column) + Optional PostgreSQL Row-Level Security (RLS)**.
- **Rationale:** Works uniformly across Liquibase, Hibernate/JPA (`@TenantId`), jOOQ, and R2DBC without per-tenant connection pools or per-tenant Liquibase orchestration. PostgreSQL RLS (`SET LOCAL app.current_tenant = '<tenantId>'`) provides defense-in-depth at the database layer.

### 1.3 Tenant Source & Edge Security Standard
- **External Boundary (`api-gateway`):**
  1. When JWT/OAuth2 authentication is active (`ReactiveJwtDecoder` present), extract `tenant_id` from the verified JWT claim and **strip/overwrite** any client-supplied `X-Tenant-Id` header to prevent tenant spoofing.
  2. When JWT authentication is disabled (local dev / integration tests), fall back to the `X-Tenant-Id` HTTP header, or a configured default tenant if `strict = false`.
- **Internal Service-to-Service & Async Messaging:**
  - Propagate the verified `X-Tenant-Id` header via `RestClient`, `WebClient`, and Kafka record headers.

---

## 2. System Flow

```mermaid
flowchart LR
    Client["Client / Webapp"] -->|"JWT (tenant_id) or X-Tenant-Id"| GW["api-gateway (WebFlux)"]
    GW -->|"Verified X-Tenant-Id"| SVC_R["catalog-service (WebFlux + R2DBC)"]
    GW -->|"Verified X-Tenant-Id"| SVC_S["order / inventory / payment (WebMVC + JPA/jOOQ)"]
    SVC_S -->|"Kafka Header: X-Tenant-Id"| KAFKA["Apache Kafka"]
    KAFKA -->|"RecordInterceptor -> TenantContext"| SVC_S
    SVC_S -->|"tenant_id + SET LOCAL app.current_tenant"| PG["PostgreSQL (Shared DB + RLS)"]
    SVC_R -->|"tenant_id + SET app.current_tenant"| PG
```

---

## 3. Requirements (`common` Module)

| ID | Requirement | Acceptance Criteria |
| :--- | :--- | :--- |
| `COM-MT-FR-001` | **Tenant Context Propagation** | `TenantContext` binds an immutable tenant ID via `ScopedValue` for imperative/virtual-thread execution and exposes a Reactor `Context` key/helper for reactive pipelines. |
| `COM-MT-FR-002` | **Tenant Resolution & Validation** | `TenantProperties` (`app.multitenancy.*`) configures `enabled`, `header-name` (default `X-Tenant-Id`), `jwt-claim-name` (default `tenant_id`), `default-tenant`, `strict`, and `allowed-tenants`. Invalid/missing tenants in strict mode fail fast. |
| `COM-MT-FR-003` | **HTTP Inbound & Outbound Propagation** | Servlet `OncePerRequestFilter` and WebFlux `WebFilter` resolve the tenant, populate SLF4J MDC (`tenantId`), and clean up after request completion. `RestClient` and `WebClient` interceptors forward the tenant header on outbound calls. |
| `COM-MT-FR-004` | **Kafka Header Propagation** | When `spring-kafka` is on the classpath, producer interceptor/template customizer injects `X-Tenant-Id` into `ProducerRecord` headers, and consumer `RecordInterceptor` binds `TenantContext` + MDC for `@KafkaListener` execution. |
| `COM-MT-FR-005` | **DB-Level Isolation Helpers** | Provide `TenantSqlSessionHelper` (PostgreSQL `SET LOCAL app.current_tenant`), JPA `CurrentTenantIdentifierResolver` (`@TenantId` support), and jOOQ `ExecuteListener` / `DSLContext` session-context helper, all guarded by `@ConditionalOnClass`. |
| `COM-MT-NFR-001` | **Zero Mandatory Dependencies** | All web, security, Kafka, JPA, jOOQ, and R2DBC integrations in `common` remain optional (`<optional>true</optional>`) and conditionally auto-configured. |
| `COM-MT-NFR-002` | **GraalVM Native & Virtual Thread Safety** | Uses `ScopedValue` (no `ThreadLocal` leaks on virtual threads) and registers reflection/config hints in `CommonRuntimeHints` where needed. |
| `COM-MT-NFR-003` | **Backward Compatibility** | Multitenancy auto-configuration is opt-in or non-breaking by default (`strict = false` unless configured) so existing single-tenant tests continue to pass until each service migrates. |

---

Catalog binds the Reactor tenant on each database connection checkout only when both `app.multitenancy.enabled` and `app.multitenancy.rls-enabled` are enabled. With no tenant, product reads return no rows and writes are denied for roles subject to RLS. The outbox worker can still claim rows across tenants. New catalog events explicitly store the subscriber’s tenant (or `default` when absent); publication uses that stored value for the Kafka tenant header.

Order generation claims each idempotency key per effective persistence tenant. An omitted tenant and an explicit tenant share a claim when they resolve to the same tenant, and each batch is saved with that tenant bound.

Payment writes the active tenant on new customers, operations, ledger entries, and outbox events, using `default` for unscoped work. The payment outbox publisher binds the stored tenant while sending each reply to Kafka, so the producer interceptor can add the tenant header. The publisher waits for Kafka acknowledgment after the binding ends. Anonymous retail registration uses the server’s `app.multitenancy.default-tenant` for both the Keycloak account and the payment customer.

## 4. Package Structure in `common`

```text
com.example.common.multitenancy
├── TenantContext.java                  # ScopedValue + Reactor Context key & helpers
├── TenantException.java                # Missing / invalid tenant exception
├── TenantProperties.java               # @ConfigurationProperties(prefix = "app.multitenancy")
├── TenantValidator.java                # Validates tenant ID format & allowed-tenants
├── web/
│   ├── TenantWebAutoConfiguration.java         # SERVLET filter + RestClient interceptor
│   ├── TenantReactiveWebAutoConfiguration.java # REACTIVE WebFilter + WebClient filter
│   ├── TenantServletFilter.java
│   ├── TenantRestClientInterceptor.java
│   ├── TenantWebFilter.java
│   └── TenantWebClientFilter.java
├── kafka/
│   ├── TenantKafkaAutoConfiguration.java
│   ├── TenantKafkaProducerInterceptor.java
│   └── TenantKafkaRecordInterceptor.java
└── data/
    ├── TenantDataAutoConfiguration.java
    ├── TenantCurrentIdentifierResolver.java    # Hibernate CurrentTenantIdentifierResolver
    └── TenantJooqExecuteListener.java          # jOOQ session variable / tenant hook
```

---

## 5. Rollout Plan

1. **Phase 1 (Completed):** Implemented `com.example.common.multitenancy` in `common`, registered auto-configurations in `AutoConfiguration.imports`, added unit tests and `ArchitectureTest` compliance.
2. **Phase 2 (Completed):** Added Keycloak `tenant_id` protocol mapper and user attributes (`clients.tf`, `users.tf`), wired `TenantWebClientFilter` in `api-gateway` (`WebClientConfiguration`), wired `TenantRestClientInterceptor` and `tenant_id` registration attribute in `retail-store-webapp` (`ClientsConfig`, `KeycloakRegistrationService`), and set `app.multitenancy.default-tenant=default`.
3. **Phase 3 (Completed — Services & DB):** Added Liquibase `tenant_id` columns, tenant indexes, and PostgreSQL RLS policies (`app.current_tenant`) across `inventory-service`, `order-service`, `payment-service`, and `catalog-service`; wired Hibernate `@TenantId`, jOOQ `tenant_id` + `TenantJooqExecuteListener`, R2DBC `BeforeConvertCallback`, `TenantWebClientFilter`, and `TenantKafkaSupport` listeners. Updated [inventory-service data-model.md](../../docs/sdd/services/inventory-service/data-model.md).

---

## Kubernetes RLS Enablement & Runtime Role Separation

PostgreSQL Row-Level Security (RLS) is now enabled across all Kubernetes environments (`ci`, `staging`, `prod`):

- **Global Config (`deployment/k8s/base/configmap.yaml`)**: `shared-config` sets `APP_MULTITENANCY_RLS_ENABLED: 'true'` so `TenantSqlSessionHelper` executes `SET LOCAL app.current_tenant = '<tenantId>'` inside every database transaction.
- **Least-Privilege Role Separation** (all four DB-backed services):
  - `catalog-service`: `SPRING_R2DBC_USERNAME=app_runtime` (`APP_RUNTIME_PASSWORD`), Liquibase uses `postgres-credentials` (`appuser`).
  - `inventory-service`, `order-service`, `payment-service`: `SPRING_DATASOURCE_USERNAME=app_runtime` (`APP_RUNTIME_PASSWORD`), Liquibase uses `SPRING_LIQUIBASE_USER` / `SPRING_LIQUIBASE_PASSWORD` (`postgres-credentials`).
- **`app_runtime` remains `NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE`**: `prod` CNPG (`postgresql-ha.yaml`) grants only `CREATEROLE` to `appuser` (no `BYPASSRLS`).
- **Verification**: `OrderRepositoryTest#enforcesFailClosedAndTenantIsolationForRuntimeRole` asserts that `app_runtime` fails closed when `app.current_tenant` is unset.

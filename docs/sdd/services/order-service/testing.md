# Testing Strategy and Inventory: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

## 1. Test Inventory

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:77170f69993cd0f905797b04d98ebef1dc2a1a9c0dfa96914f21387e7c4e269a -->

| Test Class | Category | Focus |
| :--- | :--- | :--- |
| `OrderServiceArchitectureTest` | Architecture | ArchUnit rules for package and dependency boundaries. |
| `OrderServiceRuntimeHintsTest` | AOT / Unit | GraalVM runtime hints verification. |
| `OrderTest` | Unit | `Order` entity state transitions and total calculations. |
| `OrderRequestValidationTest` | Unit | Bean Validation rules on `OrderRequest`. |
| `CatalogServiceTest` | Unit | `CatalogService` verification and circuit breaker fallback. |
| `OrderGeneratorServiceTest` | Unit | Batch order generation behavior. |
| `OrderManageServiceTest` | Unit | Saga outcome reconciliation logic. |
| `OrderServiceTest` | Unit | Order service business logic. |
| `KafkaStreamsConfigTest` | Unit / Topology | Kafka Streams join, attempt correlation, and tenant header handling. |
| `OrderControllerTest` | Slice / Unit | REST controller mapping and validation. |
| `OrderRepositoryTest` | Repository IT | JPA repository queries. |
| `OrderControllerIT` | Integration | End-to-end REST API tests with Testcontainers. |
| `OrderManageServiceIT` | Integration | Saga confirmation persistence integration tests. |
| `OrderExternalizationIT` | Integration | Spring Modulith outbox externalization to Kafka. |
| `OrderRepositoryTest#similaritySearchAndRlsIsolateTenantsUnderAppRuntime` | Integration | PostgreSQL RLS enforcement under `app_runtime`. |
| `DistributedTransactionFailureIT` | Integration | Failure handling across distributed transaction boundaries. |
| `OrderServiceEdgeCasesIT` | Integration | Edge-case behavior. |
| `OrderServicePerformanceIT` | Performance IT | QuickPerf-backed query and performance checks. |
| `SwaggerConfigIntegrationTest` | Integration | OpenAPI / Swagger endpoint verification. |
| `BaseContractTest` | Contract | Spring Cloud Contract base for `api-gateway` contracts. |

<!-- /coderabbit-ai-generated:v1 -->

## 2. Spring Cloud Contracts (`contracts/api-gateway/`)
- `orders_list.yml`
- `orders_by_customer.yml`
- `orders_search.yml`
- `orders_create.yml`
- `orders_create_without_idempotency_key.yml`
- `orders_generate_missing_idempotency_key.yml`
- `order_by_id_not_found.yml`
- `order_update.yml`
- `order_delete.yml`

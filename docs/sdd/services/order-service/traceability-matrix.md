# Traceability Matrix: Order Service

- **Service**: `order-service` (`ORD`)
- **Document Status**: `Approved`

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1e7ccbbdaaa02c5220141ebdefdea9abea17352a667845c66d76480103961328 -->

| Requirement / Rule | Primary Source | Test Reference |
| :--- | :--- | :--- |
| `ORD-FR-001`, `ORD-BR-005` | `OrderController#createOrder`, `OrderCreationIdempotency` | `OrderControllerIT`, `OrderServiceTest`, `orders_create.yml` |
| `ORD-FR-002` | `OrderController#getAllOrders`, `OrderService#findAllOrders` | `OrderControllerIT`, `orders_list.yml` |
| `ORD-FR-003`, `ORD-NFR-006` | `OrderController#getOrderById` | `OrderControllerTest`, `OrderControllerIT`, `order_by_id_not_found.yml` |
| `ORD-FR-004` | `OrderController#ordersByCustomerId` | `OrderControllerIT`, `orders_by_customer.yml` |
| `ORD-FR-005`, `ORD-BR-008` | `OrderController#searchOrders`, `OrderSearchRepository`, `KeywordOrderSearchStrategy`, `SimilarityOrderSearchStrategy` | `OrderControllerIT`, `orders_search.yml` |
| `ORD-FR-006` | `OrderController#updateOrder` | `OrderControllerIT`, `order_update.yml` |
| `ORD-FR-007`, `ORD-BR-007` | `OrderController#deleteOrder`, `OrderManageService#confirm` | `OrderControllerIT`, `OrderManageServiceIT`, `order_delete.yml` |
| `ORD-FR-008` | `OrderController#createMockOrders`, `OrderGeneratorService` | `OrderGeneratorServiceTest`, `orders_generate_missing_idempotency_key.yml` |
| `ORD-FR-009` | `CatalogService`, `CatalogServiceProxy` | `CatalogServiceTest` |
| `ORD-FR-010`, `ORD-BR-003`, `ORD-BR-004` | `KafkaStreamsConfig`, `OrderManageService` | `KafkaStreamsConfigTest`, `OrderManageServiceTest`, `OrderManageServiceIT` |
| `ORD-FR-011` | `OrderRetryScheduler`, `OrderRetryService` | Unverified (no behavioral test; AOT hints only in `OrderServiceRuntimeHintsTest`) |
| `ORD-BR-001` | `Order.java` | `OrderTest` |
| `ORD-BR-002` | `01-create_orders_table.xml` | `OrderRepositoryTest` |
| `ORD-BR-006`, `ORD-NFR-005` | `06-add-order-tenant-id-and-rls.sql`, `07-harden-order-rls-and-runtime-role.sql`, `09-order-creation-keys.sql`, `TenantDataAutoConfiguration`, `TenantSqlSessionHelper` | `OrderRepositoryTest#similaritySearchAndRlsIsolateTenantsUnderAppRuntime` |
| `ORD-NFR-008` | `OrderServiceRuntimeHints` | `OrderServiceRuntimeHintsTest` |

<!-- /coderabbit-ai-generated:v1 -->

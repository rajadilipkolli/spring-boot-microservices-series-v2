# Contract Inventory & OpenAPI Snapshot Policy

Maps every service HTTP operation (with context prefix preserved) to its executable Spring Cloud Contract YAML.

## 1. `catalog-service` (`/catalog-service`)
| Method | Path Template | Contract YAML | Status |
| :--- | :--- | :--- | :--- |
| `GET` | `/catalog-service/api/catalog` | `catalog-service/src/test/resources/contracts/api-gateway/products_list.yml` | Covered |
| `GET` | `/catalog-service/api/catalog/id/{id}` | `catalog-service/src/test/resources/contracts/api-gateway/product_by_id_not_found.yml` | Covered (`404`) |
| `GET` | `/catalog-service/api/catalog/product-code/{productCode}` | `catalog-service/src/test/resources/contracts/api-gateway/product_by_code.yml` | Covered |
| `GET` | `/catalog-service/api/catalog/exists` | `catalog-service/src/test/resources/contracts/api-gateway/products_exist.yml` | Covered |
| `POST` | `/catalog-service/api/catalog` | `catalog-service/src/test/resources/contracts/api-gateway/product_create.yml` | Covered |
| `PUT` | `/catalog-service/api/catalog/{id}` | `catalog-service/src/test/resources/contracts/api-gateway/product_update.yml` | Covered |
| `DELETE` | `/catalog-service/api/catalog/{id}` | `catalog-service/src/test/resources/contracts/api-gateway/product_delete.yml` | Covered |
| `QUERY` | `/catalog-service/api/catalog/search` | `catalog-service/src/test/resources/contracts/api-gateway/products_search.yml` | Covered |
| `POST` | `/catalog-service/api/catalog/generate` | `catalog-service/src/test/resources/contracts/api-gateway/catalog_generate_missing_idempotency_key.yml` | Covered (`400`) |

## 2. `inventory-service` (`/inventory-service`)
| Method | Path Template | Contract YAML | Status |
| :--- | :--- | :--- | :--- |
| `GET` | `/inventory-service/api/inventory` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_list.yml` | Covered |
| `GET` | `/inventory-service/api/inventory/{productCode}` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_get_not_found_404.yml` | Covered (`404`) |
| `GET` | `/inventory-service/api/inventory/product` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_by_product_codes.yml` | Covered |
| `POST` | `/inventory-service/api/inventory/generate` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_generate_missing_idempotency_key.yml` | Covered (`400`) |
| `POST` | `/inventory-service/api/inventory` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_create_invalid_400.yml` | Covered (`400`) |
| `PUT` | `/inventory-service/api/inventory/{id}` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_update_by_id.yml` | Covered |
| `PUT` | `/inventory-service/api/inventory/product/{productCode}` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_update_by_product_code.yml` | Covered |
| `DELETE` | `/inventory-service/api/inventory/{id}` | `inventory-service/src/test/resources/contracts/api-gateway/inventory_delete.yml` | Covered |

## 3. `order-service` (`/order-service`)
| Method | Path Template | Contract YAML | Status |
| :--- | :--- | :--- | :--- |
| `GET` | `/order-service/api/orders` | `order-service/src/test/resources/contracts/api-gateway/orders_list.yml` | Covered |
| `GET` | `/order-service/api/orders/{id}` | `order-service/src/test/resources/contracts/api-gateway/order_by_id_not_found.yml` | Covered (`404`) |
| `POST` | `/order-service/api/orders` | `order-service/src/test/resources/contracts/api-gateway/orders_create.yml`, `orders_create_without_idempotency_key.yml` | Covered |
| `PUT` | `/order-service/api/orders/{id}` | `order-service/src/test/resources/contracts/api-gateway/order_update.yml` | Covered |
| `DELETE` | `/order-service/api/orders/{id}` | `order-service/src/test/resources/contracts/api-gateway/order_delete.yml` | Covered |
| `POST` | `/order-service/api/orders/generate` | `order-service/src/test/resources/contracts/api-gateway/orders_generate_missing_idempotency_key.yml` | Covered (`400`) |
| `GET` | `/order-service/api/orders/customer/{id}` | `order-service/src/test/resources/contracts/api-gateway/orders_by_customer.yml` | Covered |
| `QUERY` | `/order-service/api/orders/search` | `order-service/src/test/resources/contracts/api-gateway/orders_search.yml` | Covered |

## 4. `payment-service` (`/payment-service`)
| Method | Path Template | Contract YAML | Status |
| :--- | :--- | :--- | :--- |
| `GET` | `/payment-service/api/customers` | `payment-service/src/test/resources/contracts/api-gateway/customers_list.yml` | Covered |
| `GET` | `/payment-service/api/customers/{id}` | `payment-service/src/test/resources/contracts/api-gateway/customer_by_id_not_found.yml` | Covered (`404`) |
| `GET` | `/payment-service/api/customers/name/{name}` | `payment-service/src/test/resources/contracts/api-gateway/customers_by_name.yml` | Covered |
| `GET` | `/payment-service/api/customers/by-email` | `payment-service/src/test/resources/contracts/api-gateway/customer_by_email.yml` | Covered |
| `POST` | `/payment-service/api/customers` | `payment-service/src/test/resources/contracts/api-gateway/customer_create.yml` | Covered |
| `PUT` | `/payment-service/api/customers/{id}` | `payment-service/src/test/resources/contracts/api-gateway/customer_update.yml` | Covered |
| `DELETE` | `/payment-service/api/customers/{id}` | `payment-service/src/test/resources/contracts/api-gateway/customer_delete.yml` | Covered |
| `GET` | `/payment-service/api/customers/{id}/orders` | `payment-service/src/test/resources/contracts/api-gateway/customer_orders.yml` | Covered |
| `GET` | `/payment-service/api/admin/dlt/records` | `payment-service/src/test/resources/contracts/api-gateway/dlt_records_forbidden.yml` | Covered (`403`) |
| `GET` | `/payment-service/api/admin/dlt/records/{id}` | `payment-service/src/test/resources/contracts/api-gateway/dlt_record_by_id_forbidden.yml` | Covered (`403`) |
| `POST` | `/payment-service/api/admin/dlt/records/{id}/replay` | `payment-service/src/test/resources/contracts/api-gateway/dlt_record_replay_forbidden.yml` | Covered (`403`) |
| `POST` | `/payment-service/api/admin/dlt/records/{id}/quarantine` | `payment-service/src/test/resources/contracts/api-gateway/dlt_record_quarantine_forbidden.yml` | Covered (`403`) |

## 5. `api-gateway`
| Method | Path Template | Contract YAML | Notes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/generate` | `api-gateway/src/test/resources/contracts/retail-store-webapp/gateway_generate_missing_idempotency_key.yml` | Direct handler |
| `ANY` | `/fallback/api/inventory`, `/fallback/api/inventory/`, `/fallback/api/inventory/{id}` | `api-gateway/src/test/resources/contracts/retail-store-webapp/gateway_inventory_fallback.yml` | Unrestricted fallback mapping |
| `GET` | `/` | `api-gateway/src/test/resources/contracts/retail-store-webapp/gateway_root_redirect.yml` | Functional redirect |
| `GET` | `/catalog-service/api/catalog` | `api-gateway/src/test/resources/contracts/retail-store-webapp/products_list.yml` | Forwarded route |
| `GET` | `/inventory-service/api/inventory` | `api-gateway/src/test/resources/contracts/retail-store-webapp/inventory_list.yml` | Forwarded route |
| `POST` | `/order-service/api/orders` | `api-gateway/src/test/resources/contracts/retail-store-webapp/orders_create.yml` | Forwarded route |
| `GET` | `/payment-service/api/customers/name/{name}` | `api-gateway/src/test/resources/contracts/retail-store-webapp/customers_by_name.yml` | Forwarded route |

## 6. Explicit Exclusions
- Actuator: `/*/actuator/**`, `/actuator/**`
- OpenAPI / Swagger UI: `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**`, `/*/v3/api-docs/**`, `/webjars/**`
- Framework / Error / Dev UI: `/error`, `/favicon.ico`, `/bootui/**`, `/dashboard/**`

## 7. OpenAPI Snapshots Policy
Generated OpenAPI snapshots supplement behavioral Spring Cloud Contract tests and must not be treated as proof of runtime behavior absent from generated docs. When adding snapshot tests, normalize only unstable server URLs and key ordering so real schema, parameter, response, and path diffs fail review.

> **OpenAPI 3.2 / `QUERY` Limitation (`springdoc-openapi` 3.3.0):** `springdoc-openapi` 3.3.0 depends on `swagger-models` 3.0.0, whose `PathItem.HttpMethod` enum does not include `QUERY`. Therefore, generated `/v3/api-docs` output and Swagger UI cannot represent HTTP `QUERY` operations. The canonical specification for the migrated search endpoints (`GET` removed; `QUERY` required) is published separately in [search-openapi-3.2.yaml](../../openapi/search-openapi-3.2.yaml).

/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.catalogservice.config;

import com.example.catalogservice.common.AbstractIntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class SwaggerConfigIntegrationTest extends AbstractIntegrationTest {

    @Test
    void shouldServeOpenAPIEndpoint() {
        webTestClient
                .mutate()
                // BootUI routes make the generated OpenAPI document exceed the default 256 KiB.
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(1024 * 1024))
                .responseTimeout(Duration.ofSeconds(15))
                .build()
                .get()
                .uri("/v3/api-docs")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.info.title")
                .isEqualTo("catalog-service")
                .jsonPath("$.info.description")
                .isEqualTo("APIs related to Catalog")
                .jsonPath("$.info.version")
                .isEqualTo("v1")
                // Check 8 GET/POST/PUT/DELETE catalog operations represented by swagger-models
                // 3.0.0.
                // HTTP QUERY on /api/catalog/search is documented in
                // docs/openapi/search-openapi-3.2.yaml.
                .jsonPath("$.paths['/api/catalog'].get")
                .exists()
                .jsonPath("$.paths['/api/catalog'].post")
                .exists()
                .jsonPath("$.paths['/api/catalog/id/{id}'].get")
                .exists()
                .jsonPath("$.paths['/api/catalog/{id}'].put")
                .exists()
                .jsonPath("$.paths['/api/catalog/{id}'].delete")
                .exists()
                .jsonPath("$.paths['/api/catalog/product-code/{productCode}'].get")
                .exists()
                .jsonPath("$.paths['/api/catalog/exists'].get")
                .exists()
                .jsonPath("$.paths['/api/catalog/generate'].post")
                .exists()
                .jsonPath("$.paths['/api/catalog/search'].get")
                .doesNotExist()
                // Check paginated 200 schema resolves concrete element type ProductResponse
                .jsonPath("$.components.schemas.ProductResponse")
                .exists()
                .jsonPath(
                        "$.paths['/api/catalog'].get.responses['200'].content['application/json'].schema.$ref")
                .value(ref ->
                        org.assertj.core.api.Assertions.assertThat((String) ref)
                                .contains("ProductCursorResponse"));
    }
}

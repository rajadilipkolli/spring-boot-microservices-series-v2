/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.orderservice.client.CatalogServiceProxy;
import com.example.orderservice.config.ApplicationProperties;
import com.example.orderservice.model.response.ProductVerificationResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogServiceTest {

    @Test
    void productsExistsByCodes_WhenProxySucceeds_ShouldReturnProxyResponse() {
        CatalogServiceProxy proxy = codes -> new CatalogServiceProxy.ProductExistsResponse(true);
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8080", false, null);
        CatalogService catalogService = new CatalogService(proxy, properties);
        List<String> codes = List.of("P001", "P002");

        ProductVerificationResult response = catalogService.productsExistsByCodes(codes);

        assertThat(response.exists()).isTrue();
    }

    @Test
    void productsExistsByCodes_rechecksPreviouslyConfirmedProduct() {
        CatalogServiceProxy proxy = mock(CatalogServiceProxy.class);
        CatalogService catalogService =
                new CatalogService(proxy, new ApplicationProperties("http://catalog", false, null));
        List<String> codes = List.of("P001");

        when(proxy.productsExistsByCodes(codes))
                .thenReturn(
                        new CatalogServiceProxy.ProductExistsResponse(true),
                        new CatalogServiceProxy.ProductExistsResponse(false));

        assertThat(catalogService.productsExistsByCodes(codes).exists()).isTrue();
        assertThat(catalogService.productsExistsByCodes(codes).exists()).isFalse();
    }

    @Test
    void productsExistsDefaultValue_WhenFailClosed_ShouldReturnFalse() {
        // byPassCircuitBreaker = false means fail-closed (reject orders when catalog is down)
        CatalogServiceProxy proxy =
                codes -> {
                    throw new RuntimeException("Catalog service down");
                };
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8080", false, null);
        CatalogService catalogService = new CatalogService(proxy, properties);
        List<String> codes = List.of("P001");

        ProductVerificationResult fallbackResponse =
                catalogService.productsExistsDefaultValue(
                        codes, new RuntimeException("Catalog service down"));

        assertThat(fallbackResponse.exists()).isFalse();
    }

    @Test
    void productsExistsDefaultValue_WhenFailOpenConfigured_ShouldReturnTrue() {
        // byPassCircuitBreaker = true means fail-open (only when explicitly configured)
        CatalogServiceProxy proxy =
                codes -> {
                    throw new RuntimeException("Catalog service down");
                };
        ApplicationProperties properties =
                new ApplicationProperties("http://localhost:8080", true, null);
        CatalogService catalogService = new CatalogService(proxy, properties);
        List<String> codes = List.of("P001");

        ProductVerificationResult fallbackResponse =
                catalogService.productsExistsDefaultValue(
                        codes, new RuntimeException("Catalog service down"));

        assertThat(fallbackResponse.exists()).isTrue();
    }
}

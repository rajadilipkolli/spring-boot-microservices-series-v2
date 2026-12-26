/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.orderservice.client.CatalogServiceProxy;
import com.example.orderservice.config.ApplicationProperties;
import com.example.orderservice.model.response.ProductVerificationResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogServiceCacheTest {

    @Test
    void productsExistsByCodes_cachesNormalizedConfirmedCodes() {
        CatalogServiceProxy proxy = mock(CatalogServiceProxy.class);
        ApplicationProperties props = new ApplicationProperties("http://catalog", false, null);
        CatalogService service = new CatalogService(proxy, props);

        when(proxy.productsExistsByCodes(List.of("P001")))
                .thenReturn(new CatalogServiceProxy.ProductExistsResponse(true));

        ProductVerificationResult first = service.productsExistsByCodes(List.of(" p001 "));
        ProductVerificationResult second = service.productsExistsByCodes(List.of("P001"));

        assertThat(first.exists()).isTrue();
        assertThat(second.exists()).isTrue();
        verify(proxy, times(1)).productsExistsByCodes(List.of("P001"));
    }
}

/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.logging.LogSanitizer;
import com.example.common.logging.Loggable;
import com.example.orderservice.client.CatalogServiceProxy;
import com.example.orderservice.config.ApplicationProperties;
import com.example.orderservice.model.response.ProductVerificationResult;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@Loggable
public class CatalogService implements ProductVerificationPort {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    private final CatalogServiceProxy catalogServiceProxy;
    private final ApplicationProperties applicationProperties;

    public CatalogService(
            CatalogServiceProxy catalogServiceProxy, ApplicationProperties applicationProperties) {
        this.catalogServiceProxy = catalogServiceProxy;
        this.applicationProperties = applicationProperties;
    }

    /**
     * Returns the catalog's existence result, or false when the catalog response is null. When the
     * circuit breaker invokes its fallback, the result is the configured bypass value.
     */
    @Override
    @CircuitBreaker(name = "catalog-service", fallbackMethod = "productsExistsDefaultValue")
    public ProductVerificationResult productsExistsByCodes(List<String> productCodes) {
        CatalogServiceProxy.ProductExistsResponse response =
                catalogServiceProxy.productsExistsByCodes(productCodes);
        return new ProductVerificationResult(response != null && response.exists());
    }

    ProductVerificationResult productsExistsDefaultValue(List<String> productCodes, Exception e) {
        log.error(
                "While fetching status for productCodes :{}, Exception Occurred : {}",
                LogSanitizer.sanitizeCollection(productCodes),
                LogSanitizer.sanitizeException(e));
        return new ProductVerificationResult(applicationProperties.byPassCircuitBreaker());
    }
}

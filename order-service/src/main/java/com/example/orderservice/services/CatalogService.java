/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.logging.LogSanitizer;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.example.orderservice.client.CatalogServiceProxy;
import com.example.orderservice.config.ApplicationProperties;
import com.example.orderservice.model.response.ProductVerificationResult;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@Loggable
public class CatalogService implements ProductVerificationPort {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    private final CatalogServiceProxy catalogServiceProxy;
    private final ApplicationProperties applicationProperties;
    private final Cache<String, Boolean> existingProductCache =
            Caffeine.newBuilder()
                    .expireAfterWrite(Duration.ofMinutes(5))
                    .maximumSize(10_000)
                    .build();

    public CatalogService(
            CatalogServiceProxy catalogServiceProxy, ApplicationProperties applicationProperties) {
        this.catalogServiceProxy = catalogServiceProxy;
        this.applicationProperties = applicationProperties;
    }

    /**
     * Returns the catalog's existence result, or false when the catalog response is null. Uses a
     * short-TTL tenant-scoped Caffeine cache for confirmed product codes to avoid redundant remote
     * calls. When the circuit breaker invokes its fallback, the result is the configured bypass
     * value.
     */
    @Override
    @CircuitBreaker(name = "catalog-service", fallbackMethod = "productsExistsDefaultValue")
    public ProductVerificationResult productsExistsByCodes(List<String> productCodes) {
        if (productCodes.isEmpty()) {
            return new ProductVerificationResult(true);
        }
        String tenantId = TenantContext.getTenantId().orElse("default");
        List<String> missingCodes = new ArrayList<>();
        for (String code : productCodes) {
            String normalized = normalizeCode(code);
            if (!Boolean.TRUE.equals(
                    existingProductCache.getIfPresent(cacheKey(tenantId, normalized)))) {
                missingCodes.add(normalized);
            }
        }
        if (missingCodes.isEmpty()) {
            return new ProductVerificationResult(true);
        }
        CatalogServiceProxy.ProductExistsResponse response =
                catalogServiceProxy.productsExistsByCodes(missingCodes);
        boolean exists = response != null && response.exists();
        if (exists) {
            for (String code : missingCodes) {
                existingProductCache.put(cacheKey(tenantId, code), Boolean.TRUE);
            }
        }
        return new ProductVerificationResult(exists);
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static String cacheKey(String tenantId, String normalizedCode) {
        return tenantId + ":" + normalizedCode;
    }

    ProductVerificationResult productsExistsDefaultValue(List<String> productCodes, Exception e) {
        log.error(
                "While fetching status for productCodes :{}, Exception Occurred : {}",
                LogSanitizer.sanitizeCollection(productCodes),
                LogSanitizer.sanitizeException(e));
        return new ProductVerificationResult(applicationProperties.byPassCircuitBreaker());
    }
}

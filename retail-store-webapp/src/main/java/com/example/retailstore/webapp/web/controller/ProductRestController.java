package com.example.retailstore.webapp.web.controller;

import com.example.common.logging.LogSanitizer;
import com.example.retailstore.webapp.clients.catalog.CatalogServiceClient;
import com.example.retailstore.webapp.clients.catalog.ProductCursorResponse;
import com.example.retailstore.webapp.clients.catalog.ProductExistsResponse;
import com.example.retailstore.webapp.clients.catalog.ProductRequest;
import com.example.retailstore.webapp.clients.catalog.ProductResponse;
import com.example.retailstore.webapp.exception.InvalidRequestException;
import jakarta.validation.Valid;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ProductRestController {

    private static final Logger log = LoggerFactory.getLogger(ProductRestController.class);
    private final CatalogServiceClient catalogServiceClient;

    ProductRestController(CatalogServiceClient catalogServiceClient) {
        this.catalogServiceClient = catalogServiceClient;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(value = "/api/products", consumes = MediaType.APPLICATION_JSON_VALUE)
    ProductResponse createProduct(@Valid @RequestBody ProductRequest productRequest) {
        log.info("Creating new product: {}", LogSanitizer.sanitizeForLog(String.valueOf(productRequest)));
        try {
            ProductExistsResponse existsResponse =
                    catalogServiceClient.productExists(List.of(productRequest.productCode()));
            if (existsResponse != null && existsResponse.exists()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Product with code " + productRequest.productCode() + " already exists");
            }
            return catalogServiceClient.createProduct(productRequest);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (HttpClientErrorException.Conflict e) {
            log.warn("Product already exists: {}", LogSanitizer.sanitizeForLog(productRequest.productCode()));
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Product with code " + productRequest.productCode() + " already exists", e);
        } catch (Exception e) {
            log.error("Error creating product: {}", LogSanitizer.sanitizeException(e));
            throw new InvalidRequestException("Failed to create product", e);
        }
    }

    @GetMapping("/api/products/exists")
    ProductExistsResponse productExists(@RequestParam String productCode) {
        log.info("Checking if product exists: {}", LogSanitizer.sanitizeForLog(productCode));
        try {
            return catalogServiceClient.productExists(List.of(productCode));
        } catch (Exception e) {
            log.error("Error checking product existence: {}", LogSanitizer.sanitizeException(e));
            throw new InvalidRequestException("Failed to check product existence", e);
        }
    }

    @GetMapping("/api/products")
    ProductCursorResponse products(
            @RequestParam(defaultValue = "10") int limit, @RequestParam(required = false) @Nullable String cursor) {
        log.info(
                "Fetching products limit={} cursor={}",
                LogSanitizer.sanitizeForLog(String.valueOf(limit)),
                LogSanitizer.sanitizeForLog(String.valueOf(cursor)));
        try {
            return catalogServiceClient.getProducts(limit, cursor);
        } catch (Exception e) {
            log.error("Error fetching products: {}", LogSanitizer.sanitizeException(e));
            throw new InvalidRequestException("Failed to fetch products", e);
        }
    }
}

/*
 * Licensed under the MIT License.
 * Copyright (c) 2021-2026 Raja Kolli.
 */

package com.example.catalogservice.web.controllers;

import com.example.catalogservice.exception.ProductNotFoundException;
import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductExistsResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.services.ProductService;
import com.example.catalogservice.utils.AppConstants;
import com.example.catalogservice.web.api.ProductApi;
import com.example.common.logging.Loggable;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/catalog")
@Loggable
@Validated
public class ProductController implements ProductApi {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ProductCursorResponse> getAllProducts(
            @RequestParam(defaultValue = AppConstants.DEFAULT_CURSOR_LIMIT, required = false)
                    int limit,
            @RequestParam(required = false) String cursor) {
        return productService.findAllProducts(limit, cursor);
    }

    @GetMapping(value = "/id/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductResponse>> getProductById(@PathVariable Long id) {
        return productService.findProductById(id).map(ResponseEntity::ok);
    }

    @GetMapping(value = "/product-code/{productCode}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductResponse>> getProductByProductCode(
            @PathVariable String productCode,
            @RequestParam(required = false) Boolean fetchInStock,
            @RequestParam(required = false) Integer delay) {
        boolean fetch = fetchInStock != null && fetchInStock;
        Mono<ProductResponse> mono = productService.findProductByProductCode(productCode, fetch);
        if (delay != null && delay > 0) {
            mono = mono.delayElement(Duration.ofSeconds(delay));
        }
        return mono.map(ResponseEntity::ok);
    }

    @GetMapping(value = "/exists", produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductExistsResponse>> productExistsByProductCodes(
            @RequestParam List<String> productCodes) {
        return productService
                .productExistsByProductCodes(productCodes)
                .map(exists -> ResponseEntity.ok(new ProductExistsResponse(exists)));
    }

    @GetMapping(value = "/exists", params = "productCode")
    public Mono<ResponseEntity<ProductExistsResponse>> productExistsByProductCode(
            @RequestParam String productCode) {
        return productExistsByProductCodes(List.of(productCode));
    }

    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductResponse>> createProduct(
            @RequestBody @Valid ProductRequest productRequest,
            @RequestParam(defaultValue = "false") boolean failIfExists) {
        return (failIfExists
                        ? productService.createProductStrict(productRequest)
                        : productService.saveProduct(productRequest))
                .map(productResponse -> {
                    URI location = URI.create("/api/catalog/id/" + productResponse.id());
                    return ResponseEntity.created(location).body(productResponse);
                });
    }

    @PutMapping(
            value = "/{id}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductResponse>> updateProduct(
            @PathVariable Long id, @RequestBody @Valid ProductRequest productRequest) {
        return productService
                .updateProduct(id, productRequest)
                .map(ResponseEntity::ok)
                .switchIfEmpty(Mono.error(new ProductNotFoundException(id)));
    }

    @DeleteMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ResponseEntity<ProductResponse>> deleteProduct(@PathVariable Long id) {
        return productService
                .findByIdWithMapping(id)
                .flatMap(product ->
                        productService
                                .deleteProductById(id)
                                .then(Mono.just(ResponseEntity.ok(product))))
                .switchIfEmpty(Mono.just(ResponseEntity.notFound().build()));
    }

    @RequestMapping(
            value = "/search",
            method = RequestMethod.QUERY,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Override
    public Mono<ProductCursorResponse> searchProducts(
            @RequestParam(required = false) String term,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = AppConstants.DEFAULT_CURSOR_LIMIT, required = false)
                    int limit,
            @RequestParam(required = false) String cursor) {

        if (term != null && !term.isEmpty() && minPrice != null && maxPrice != null) {
            return productService.searchProductsByTermAndPriceRange(
                    term, minPrice, maxPrice, limit, cursor);
        }
        if (term != null && !term.isEmpty()) {
            return productService.searchProductsByTerm(term, limit, cursor);
        }
        if (minPrice != null && maxPrice != null) {
            return productService.searchProductsByPriceRange(minPrice, maxPrice, limit, cursor);
        }
        return productService.findAllProducts(limit, cursor);
    }
}

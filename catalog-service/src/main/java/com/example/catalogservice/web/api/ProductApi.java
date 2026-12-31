/*
 * Licensed under the MIT License.
 * Copyright (c) 2025-2026 Raja Kolli.
 */

package com.example.catalogservice.web.api;

import com.example.catalogservice.model.request.ProductRequest;
import com.example.catalogservice.model.response.ProductCursorResponse;
import com.example.catalogservice.model.response.ProductExistsResponse;
import com.example.catalogservice.model.response.ProductResponse;
import com.example.catalogservice.utils.AppConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import reactor.core.publisher.Mono;

@Tag(name = "product")
public interface ProductApi {

    @Operation(
            summary = "Get all products",
            description =
                    "Retrieves active products ordered by ascending ID using opaque cursor pagination.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Successful retrieval of products"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid limit or malformed/mismatched cursor",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    Mono<ProductCursorResponse> getAllProducts(
            @Parameter(
                            name = "limit",
                            description = "Number of items per page (1..100)",
                            example = AppConstants.DEFAULT_CURSOR_LIMIT)
                    @RequestParam(
                            defaultValue = AppConstants.DEFAULT_CURSOR_LIMIT,
                            required = false)
                    int limit,
            @Parameter(name = "cursor", description = "Opaque pagination cursor")
                    @RequestParam(required = false)
                    String cursor);

    @Operation(
            summary = "Get product by ID",
            description = "Retrieves a single product by its database ID.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Product found",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema = @Schema(implementation = ProductResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Product not found",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    Mono<ResponseEntity<ProductResponse>> getProductById(
            @Parameter(name = "id", description = "Product ID", example = "1") @PathVariable
                    Long id);

    @Operation(
            summary = "Get product by code",
            description = "Retrieves a single product by its unique product code.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Product found",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema = @Schema(implementation = ProductResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Product not found",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    Mono<ResponseEntity<ProductResponse>> getProductByProductCode(
            @Parameter(name = "productCode", description = "Product code", example = "P001")
                    @PathVariable
                    String productCode,
            @Parameter(
                            name = "fetchInStock",
                            description = "Whether to fetch current inventory stock status")
                    @RequestParam(required = false)
                    Boolean fetchInStock,
            @Parameter(name = "delay", description = "Simulated delay in seconds before response")
                    @RequestParam(required = false)
                    Integer delay);

    @Operation(
            summary = "Check products exist by codes",
            description = "Verifies if products exist for the given list of product codes.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Product existence checked successfully",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                ProductExistsResponse.class)))
            })
    Mono<ResponseEntity<ProductExistsResponse>> productExistsByProductCodes(
            @Parameter(name = "productCodes", description = "List of product codes to check")
                    @RequestParam
                    List<String> productCodes);

    @Operation(
            summary = "Create product",
            description = "Creates a new product in the catalog.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "201",
                        description = "Product created successfully",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema = @Schema(implementation = ProductResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid product request content",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "409",
                        description = "Product code already exists or conflict occurred",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    Mono<ResponseEntity<ProductResponse>> createProduct(
            @RequestBody @Valid ProductRequest productRequest,
            @Parameter(description = "Return 409 if the product code is already active")
                    @RequestParam(defaultValue = "false")
                    boolean failIfExists);

    @Operation(
            summary = "Update product",
            description = "Updates an existing product by its ID.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Product updated successfully",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema = @Schema(implementation = ProductResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid product request content",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Product not found",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "409",
                        description = "Conflict occurred during update",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    Mono<ResponseEntity<ProductResponse>> updateProduct(
            @Parameter(name = "id", description = "Product ID", example = "1") @PathVariable
                    Long id,
            @RequestBody @Valid ProductRequest productRequest);

    @Operation(
            summary = "Delete product",
            description = "Soft-deletes a product by its ID.",
            tags = {"product"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Product deleted successfully",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                                        schema = @Schema(implementation = ProductResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Product not found",
                        content = @Content)
            })
    Mono<ResponseEntity<ProductResponse>> deleteProduct(
            @Parameter(name = "id", description = "Product ID", example = "1") @PathVariable
                    Long id);

    @Operation(
            summary = "Search products by term, price range, or both",
            description =
                    "Searches products using text term and/or price range with opaque cursor pagination.",
            tags = {"product-search"},
            responses = {
                @ApiResponse(responseCode = "200", description = "Successful search operation"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Bad Request",
                        content = {
                            @Content(
                                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))
                        })
            })
    Mono<ProductCursorResponse> searchProducts(
            @Parameter(
                            name = "term",
                            description = "Text to search for in product name or description")
                    @RequestParam(required = false)
                    String term,
            @Parameter(
                            name = "minPrice",
                            description = "Minimum price range for filtering products")
                    @RequestParam(required = false)
                    BigDecimal minPrice,
            @Parameter(
                            name = "maxPrice",
                            description = "Maximum price range for filtering products")
                    @RequestParam(required = false)
                    BigDecimal maxPrice,
            @Parameter(
                            name = "limit",
                            description = "Number of items per page (1..100)",
                            example = AppConstants.DEFAULT_CURSOR_LIMIT)
                    @RequestParam(
                            defaultValue = AppConstants.DEFAULT_CURSOR_LIMIT,
                            required = false)
                    int limit,
            @Parameter(name = "cursor", description = "Opaque pagination cursor")
                    @RequestParam(required = false)
                    String cursor);
}

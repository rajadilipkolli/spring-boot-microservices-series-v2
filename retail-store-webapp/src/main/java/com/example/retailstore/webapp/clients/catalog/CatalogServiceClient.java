package com.example.retailstore.webapp.clients.catalog;

import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.client.annotation.ClientRegistrationId;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("/catalog-service")
public interface CatalogServiceClient {

    /**
     * Retrieves catalog products using the authenticated user's {@code retailstore-webapp} OAuth2
     * registration with cursor pagination.
     *
     * @param limit maximum number of products to return (1..100)
     * @param cursor optional opaque cursor token for the next page
     * @return the cursor-paginated product list returned by the catalog service
     */
    @ClientRegistrationId("retailstore-webapp")
    @GetExchange("/api/catalog")
    ProductCursorResponse getProducts(
            @RequestParam(defaultValue = "10") int limit, @RequestParam(required = false) @Nullable String cursor);

    /**
     * Creates a catalog product using the {@code retailstore-webapp} OAuth2 registration.
     * Authorization and downstream request failures propagate to the caller.
     *
     * @param productRequest product details to submit
     * @return the created product returned by the catalog service
     */
    @ClientRegistrationId("retailstore-webapp")
    @PostExchange("/api/catalog?failIfExists=true")
    ProductResponse createProduct(@RequestBody ProductRequest productRequest);

    /**
     * Checks whether the supplied product code already exists in the current tenant's catalog.
     *
     * @param productCode product code to check
     * @return response indicating whether the product code exists
     */
    @ClientRegistrationId("retailstore-webapp")
    @GetExchange("/api/catalog/exists")
    ProductExistsResponse productExists(@RequestParam String productCode);
}

package com.example.retailstore.webapp.clients.catalog;

import com.example.common.dto.PagedResult;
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
     * registration.
     *
     * @param pageNo zero-based page number to fetch
     * @return the paginated product list returned by the catalog service
     */
    @ClientRegistrationId("retailstore-webapp")
    @GetExchange("/api/catalog")
    PagedResult<ProductResponse> getProducts(@RequestParam int pageNo);

    /**
     * Creates a catalog product using the {@code retailstore-webapp} OAuth2 registration.
     * Authorization and downstream request failures propagate to the caller.
     *
     * @param productRequest product details to submit
     * @return the created product returned by the catalog service
     */
    @ClientRegistrationId("retailstore-webapp")
    @PostExchange("/api/catalog")
    ProductResponse createProduct(@RequestBody ProductRequest productRequest);
}

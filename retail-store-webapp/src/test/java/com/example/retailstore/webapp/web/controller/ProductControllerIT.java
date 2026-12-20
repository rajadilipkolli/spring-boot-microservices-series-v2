package com.example.retailstore.webapp.web.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import com.example.common.dto.PagedResult;
import com.example.retailstore.webapp.clients.catalog.ProductRequest;
import com.example.retailstore.webapp.clients.catalog.ProductResponse;
import com.example.retailstore.webapp.common.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;

class ProductControllerIT extends AbstractIntegrationTest {

    private ClientRegistration clientRegistration() {
        return clientRegistrationRepository.findByRegistrationId("retailstore-webapp");
    }

    /**
     * Verifies that a numeric catalog ID is exposed as a string while product and page details are
     * preserved.
     */
    @Test
    void testProducts() {
        // Example stub for catalog service
        gatewayServiceMock.stubFor(get(urlEqualTo("/catalog-service/api/catalog?pageNo=0"))
                .withHeader(HttpHeaders.AUTHORIZATION, matching("Bearer .+"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                            {
                              "data": [
                                {
                                  "id": 1,
                                  "productCode": "TESTPROD001",
                                  "productName": "Test Product",
                                  "description": "A beautiful product",
                                  "price": 10.0,
                                  "inStock": true
                                }
                              ],
                              "totalElements": 1,
                              "pageNumber": 1,
                              "totalPages": 1,
                              "isFirst": true,
                              "isLast": true,
                              "hasNext": false,
                              "hasPrevious": false
                            }
                        """)));

        mockMvcTester
                .get()
                .uri("/api/products")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .assertThat()
                .hasContentType(MediaType.APPLICATION_JSON)
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .convertTo(PagedResult.class)
                .satisfies(pagedResult -> {
                    assertThat(pagedResult).isNotNull();

                    // Assertions for PagedResult fields
                    assertThat(pagedResult.totalElements()).isEqualTo(1L);
                    assertThat(pagedResult.pageNumber()).isEqualTo(1);
                    assertThat(pagedResult.totalPages()).isEqualTo(1);
                    assertThat(pagedResult.isFirst()).isTrue();
                    assertThat(pagedResult.isLast()).isTrue();
                    assertThat(pagedResult.hasNext()).isFalse();
                    assertThat(pagedResult.hasPrevious()).isFalse();

                    // Assertions for the data content
                    assertThat(pagedResult.data()).isNotEmpty().hasSize(1);

                    // Due to type erasure with PagedResult.class, pagedResult.data() will be List<Object>,
                    // where each Object is a LinkedHashMap.
                    Object rawProductData = pagedResult.data().getFirst();
                    assertThat(rawProductData).isInstanceOf(Map.class);
                    @SuppressWarnings("unchecked") // Safe cast after isInstanceOf check
                    Map<String, Object> productMap = (Map<String, Object>) rawProductData;

                    assertThat(productMap.get("id")).isEqualTo("1");
                    assertThat(productMap.get("productCode")).isEqualTo("TESTPROD001");
                    assertThat(productMap.get("productName")).isEqualTo("Test Product");
                    assertThat(productMap.get("description")).isEqualTo("A beautiful product");
                    assertThat(productMap.get("imageUrl")).isNull();
                    assertThat(productMap.get("price")).isEqualTo(10.0);
                    assertThat(productMap.get("inStock")).isEqualTo(true);
                });
    }

    /**
     * Verifies an administrator can create a product and receive its decimal price from the
     * catalog.
     */
    @Test
    void testCreateProduct() {
        // Example stub for catalog service
        gatewayServiceMock.stubFor(post(urlEqualTo("/catalog-service/api/catalog"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                            {
                              "id": 100,
                              "productCode": "NEWPROD001",
                              "productName": "New Product",
                              "description": "A newly created product",
                              "price": 19.99,
                              "inStock": true
                            }
                        """)));

        ProductRequest productRequest = new ProductRequest(
                "NEWPROD001", "New Product", "A newly created product", null, BigDecimal.valueOf(19.99));

        mockMvcTester
                .post()
                .uri("/api/products")
                .with(csrf())
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(productRequest)) // Serialize request body to JSON
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(ProductResponse.class)
                .satisfies(response -> {
                    assertThat(response).isNotNull();
                    assertThat(response.id()).isEqualTo(100L);
                    assertThat(response.productCode()).isEqualTo("NEWPROD001");
                    assertThat(response.productName()).isEqualTo("New Product");
                    assertThat(response.description()).isEqualTo("A newly created product");
                    assertThat(response.price()).isEqualByComparingTo(BigDecimal.valueOf(19.99));
                    assertThat(response.inStock()).isTrue();
                });
    }

    @Test
    void shouldShowCreateProductFormOnlyForAdmin() {
        mockMvcTester
                .get()
                .uri("/products")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .bodyText()
                .contains("id=\"createProductForm\"")
                .contains("/js/products-admin.js");

        mockMvcTester
                .get()
                .uri("/products")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .bodyText()
                .doesNotContain("id=\"createProductForm\"")
                .doesNotContain("/js/products-admin.js");
    }
}

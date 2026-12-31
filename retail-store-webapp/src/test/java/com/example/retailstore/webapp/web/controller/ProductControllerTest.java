package com.example.retailstore.webapp.web.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.example.retailstore.webapp.clients.catalog.CatalogServiceClient;
import com.example.retailstore.webapp.clients.catalog.ProductCursorResponse;
import com.example.retailstore.webapp.clients.catalog.ProductExistsResponse;
import com.example.retailstore.webapp.clients.catalog.ProductRequest;
import com.example.retailstore.webapp.clients.catalog.ProductResponse;
import com.example.retailstore.webapp.config.SecurityConfig;
import com.example.retailstore.webapp.services.SecurityHelper;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = {ProductViewController.class, ProductRestController.class})
@Import({SecurityConfig.class, SecurityHelper.class})
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @MockitoBean
    private CatalogServiceClient catalogServiceClient;

    @Autowired
    private JsonMapper jsonMapper;

    private ProductCursorResponse cursorResult;

    /**
     * Builds a single page of product response fixtures with decimal prices.
     */
    @BeforeEach
    void setUp() {
        // Set up test data
        List<ProductResponse> productResponseList = List.of(
                new ProductResponse(
                        1L, "PROD-1", "Test Product 1", "Description 1", "image1.jpg", BigDecimal.valueOf(10.99), true),
                new ProductResponse(
                        2L, "PROD-2", "Test Product 2", "Description 2", "image2.jpg", BigDecimal.valueOf(20.99), true),
                new ProductResponse(
                        3L,
                        "PROD-3",
                        "Test Product 3",
                        "Description 3",
                        "image3.jpg",
                        BigDecimal.valueOf(30.99),
                        true));

        cursorResult = new ProductCursorResponse(productResponseList, false, null);
    }

    @Test
    @WithMockUser
    void index_shouldRedirectToProductsPage() throws Exception {
        mockMvc.perform(get("/").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"));
    }

    @Test
    @WithMockUser
    void showProductsPage_shouldRenderProducts() throws Exception {
        mockMvc.perform(get("/products").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("products"))
                .andExpect(model().attribute("pageNo", 0));
    }

    @Test
    @WithMockUser
    void showProductsPage_shouldRenderProductsWithSpecifiedPage() throws Exception {
        int pageNumber = 2;
        mockMvc.perform(get("/products")
                        .param("page", String.valueOf(pageNumber))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("products"))
                .andExpect(model().attribute("pageNo", pageNumber));
    }

    /** Verifies that the product page returns string product IDs and pagination metadata. */
    @Test
    @WithMockUser
    void products_shouldReturnCursorResult() throws Exception {
        when(catalogServiceClient.getProducts(10, null)).thenReturn(cursorResult);

        mockMvc.perform(get("/api/products").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].id", is("1")))
                .andExpect(jsonPath("$.data[0].productCode", is("PROD-1")))
                .andExpect(jsonPath("$.data[0].productName", is("Test Product 1")))
                .andExpect(jsonPath("$.data[0].price", is(10.99)))
                .andExpect(jsonPath("$.data[1].id", is("2")))
                .andExpect(jsonPath("$.data[2].id", is("3")))
                .andExpect(jsonPath("$.hasNext", is(false)))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    @WithMockUser
    void products_shouldForwardLimitAndCursor() throws Exception {
        when(catalogServiceClient.getProducts(5, "cursor-123")).thenReturn(cursorResult);

        mockMvc.perform(get("/api/products")
                        .param("limit", "5")
                        .param("cursor", "cursor-123")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)));
    }

    /**
     * Verifies that an administrator can create a product and receive its details with a string
     * ID.
     */
    @Test
    @WithMockUser(roles = "ADMIN") // Ensure the user has ADMIN role
    void createProduct_shouldReturnCreatedProduct() throws Exception {
        ProductRequest productRequest =
                new ProductRequest("PROD-4", "New Product", "New Description", "image4.jpg", BigDecimal.valueOf(40.99));
        ProductResponse productResponse = new ProductResponse(
                4L, "PROD-4", "New Product", "New Description", "image4.jpg", BigDecimal.valueOf(40.99), true);

        when(catalogServiceClient.productExists(List.of("PROD-4"))).thenReturn(new ProductExistsResponse(false));
        when(catalogServiceClient.createProduct(any(ProductRequest.class))).thenReturn(productResponse);

        mockMvc.perform(post("/api/products")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(productRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is("4")))
                .andExpect(jsonPath("$.productCode", is("PROD-4")))
                .andExpect(jsonPath("$.productName", is("New Product")))
                .andExpect(jsonPath("$.description", is("New Description")))
                .andExpect(jsonPath("$.price", is(40.99)));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createProduct_shouldReturnConflictWhenProductCodeAlreadyExists() throws Exception {
        ProductRequest productRequest =
                new ProductRequest("PROD-1", "Duplicate Product", "Desc", "image.jpg", BigDecimal.valueOf(10.00));
        when(catalogServiceClient.productExists(List.of("PROD-1"))).thenReturn(new ProductExistsResponse(true));

        mockMvc.perform(post("/api/products")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(productRequest)))
                .andExpect(status().isConflict());

        verify(catalogServiceClient, never()).createProduct(any(ProductRequest.class));
    }

    /**
     * Verifies an authenticated product creation request without a CSRF token is forbidden.
     */
    @Test
    @WithMockUser
    void createProduct_shouldRejectRequestWithoutCsrfToken() throws Exception {
        ProductRequest productRequest =
                new ProductRequest("PROD-4", "New Product", "New Description", "image4.jpg", BigDecimal.valueOf(40.99));

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(productRequest)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser
    void productExists_shouldReturnExistsFlag() throws Exception {
        when(catalogServiceClient.productExists(List.of("PROD-1"))).thenReturn(new ProductExistsResponse(true));

        mockMvc.perform(get("/api/products/exists")
                        .param("productCode", "PROD-1")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists", is(true)));
    }

    @Test
    @WithMockUser
    void products_shouldHandleErrorWhenServiceFails() throws Exception {
        when(catalogServiceClient.getProducts(anyInt(), isNull()))
                .thenThrow(new HttpClientErrorException(HttpStatus.INTERNAL_SERVER_ERROR, "Service unavailable"));

        mockMvc.perform(get("/api/products").with(csrf())).andExpect(status().isBadRequest());
    }
}

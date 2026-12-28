package com.example.retailstore.webapp.web.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.example.common.dto.PagedResult;
import com.example.retailstore.webapp.clients.customer.CustomerRequest;
import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.clients.customer.CustomerServiceClient;
import com.example.retailstore.webapp.clients.order.Address;
import com.example.retailstore.webapp.clients.order.CreateOrderRequest;
import com.example.retailstore.webapp.clients.order.OrderConfirmationDTO;
import com.example.retailstore.webapp.clients.order.OrderItemRequest;
import com.example.retailstore.webapp.clients.order.OrderItemResponse;
import com.example.retailstore.webapp.clients.order.OrderRequestExternal;
import com.example.retailstore.webapp.clients.order.OrderResponse;
import com.example.retailstore.webapp.clients.order.OrderServiceClient;
import com.example.retailstore.webapp.config.SecurityConfig;
import com.example.retailstore.webapp.services.OrderService;
import com.example.retailstore.webapp.services.SecurityHelper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = {OrderViewController.class, OrderRestController.class, CartViewController.class})
@Import({SecurityConfig.class, OrderService.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MockMvcTester mockMvcTester;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @MockitoBean
    private OrderServiceClient orderServiceClient;

    @MockitoBean
    private CustomerServiceClient customerServiceClient;

    @MockitoBean(name = "securityHelper")
    private SecurityHelper securityHelper;

    @Autowired
    private JsonMapper jsonMapper;

    private List<OrderResponse> orderResponseList;
    private PagedResult<OrderResponse> pagedResult;
    private CustomerResponse customerResponse;
    private OrderConfirmationDTO orderConfirmation;

    /**
     * Creates order and customer fixtures and stubs the authenticated user for controller tests.
     */
    @BeforeEach
    void setUp() {
        // Set up test data for orders
        Address address = new Address("123 Test St", "Apt 4", "Test City", "Test State", "12345", "Test Country");

        List<OrderItemResponse> orderItems = List.of(
                new OrderItemResponse(1L, "PROD-1", 2, BigDecimal.valueOf(10.99), BigDecimal.valueOf(21.98)),
                new OrderItemResponse(2L, "PROD-2", 1, BigDecimal.valueOf(20.99), BigDecimal.valueOf(20.99)));

        // Create OrderResponse instances using the constructor
        OrderResponse order1 =
                new OrderResponse(1L, 1L, "NEW", "", address, Instant.now(), BigDecimal.valueOf(42.97), orderItems);
        OrderResponse order2 = new OrderResponse(
                2L,
                1L,
                "DELIVERED",
                "",
                address,
                Instant.now().minus(1, ChronoUnit.DAYS),
                BigDecimal.valueOf(30.99),
                List.of(new OrderItemResponse(3L, "PROD-3", 1, BigDecimal.valueOf(30.99), BigDecimal.valueOf(30.99))));

        orderResponseList = List.of(order1, order2);

        pagedResult = new PagedResult<>(
                orderResponseList,
                2L, // Total elements
                0, // Page number
                1, // Total pages
                true, // Is first
                true, // Is last
                false, // Has next
                false // Has previous
                );

        // Set up customer response
        customerResponse = new CustomerResponse(
                1L,
                "Test User",
                "test@example.com",
                "1234567890",
                "123 Test St",
                null,
                "Test City",
                "TS",
                "12345",
                "US",
                BigDecimal.valueOf(5000));

        // Set up order confirmation
        orderConfirmation = new OrderConfirmationDTO(123L, 1L, "NEW");

        // Mock security helper
        when(securityHelper.getLoggedInUserEmail()).thenReturn("test@example.com");

        when(customerServiceClient.getCustomerByEmail("test@example.com")).thenReturn(customerResponse);
    }

    @Test
    @WithMockUser
    void cart_shouldRenderCartPageAndProcessTemplateWithoutErrors() throws Exception {
        // Given
        // Use MockMvc to render the template and check for successful processing
        mockMvc.perform(get("/cart").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("cart"))
                .andExpect(model().attribute("customer", customerResponse))
                .andExpect(content().string(containsString("Place Order")));
    }

    @Test
    @WithMockUser
    void cart_shouldOfferProfileRecoveryInsteadOfCheckoutWhenCustomerIsMissing() throws Exception {
        when(customerServiceClient.getCustomerByEmail("test@example.com"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", null, null, null));

        mockMvc.perform(get("/cart").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("cart"))
                .andExpect(model().attributeDoesNotExist("customer"))
                .andExpect(content().string(containsString("Ask your store administrator to restore it")))
                .andExpect(content().string(not(containsString("Place Order"))));
    }

    @Test
    @WithMockUser
    void showOrderDetails_shouldRenderOrderDetailsPage() throws Exception {
        String orderNumber = "ORDER-123";

        mockMvc.perform(get("/orders/{orderNumber}", orderNumber).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("order_details"))
                .andExpect(model().attribute("orderNumber", orderNumber));
    }

    /**
     * Verifies that order lookup exposes string order and customer IDs alongside item and customer
     * details.
     */
    @Test
    @WithMockUser
    void getOrder_shouldReturnOrderDetails() throws Exception {
        String orderNumber = "ORDER-123";
        OrderResponse orderResponse = orderResponseList.getFirst();
        // Manually set the customer for the test case
        orderResponse.setCustomer(customerResponse);

        when(orderServiceClient.getOrder(anyString())).thenReturn(orderResponse);

        mockMvc.perform(get("/api/orders/{orderNumber}", orderNumber).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId", is("1")))
                .andExpect(jsonPath("$.customerId", is("1")))
                .andExpect(jsonPath("$.status", is("NEW")))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].productId", is("PROD-1")))
                .andExpect(jsonPath("$.items[0].quantity", is(2)))
                .andExpect(jsonPath("$.customer.name", is("Test User"))) // Added assertion for customer name
                .andExpect(jsonPath("$.customer.email", is("test@example.com"))); // Added assertion for customer email
    }

    @Test
    @WithMockUser
    void getOrder_shouldReturnNotFoundWhenCustomerIdDoesNotMatch() throws Exception {
        String orderNumber = "ORDER-123";
        OrderResponse orderResponse = orderResponseList.getFirst();
        // The mock user has customerId = 1 (from setUp), we mock the order to belong to customerId = 999
        orderResponse.setCustomerId(999L);
        when(orderServiceClient.getOrder(anyString())).thenReturn(orderResponse);

        mockMvc.perform(get("/api/orders/{orderNumber}", orderNumber).with(csrf()))
                .andExpect(status().isNotFound()); // OrderController converts mismatch to 404 ResourceNotFoundException
    }

    @Test
    @WithMockUser
    void showOrders_shouldRenderOrdersPage() throws Exception {
        mockMvc.perform(get("/orders").with(csrf())).andExpect(status().isOk()).andExpect(view().name("orders"));
    }

    /**
     * Verifies that the customer order page contains string IDs, order details, and pagination
     * metadata.
     */
    @Test
    @WithMockUser
    void getOrders_shouldReturnPagedOrders() throws Exception {
        when(orderServiceClient.getOrdersByCustomer(any(Long.class))).thenReturn(pagedResult);

        mockMvc.perform(get("/api/orders").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].orderId", is("1")))
                .andExpect(jsonPath("$.data[0].customerId", is("1")))
                .andExpect(jsonPath("$.data[0].status", is("NEW")))
                .andExpect(jsonPath("$.data[0].items", hasSize(2)))
                .andExpect(jsonPath("$.data[1].orderId", is("2")))
                .andExpect(jsonPath("$.data[1].status", is("DELIVERED")))
                .andExpect(jsonPath("$.totalElements", is(2)));
    }

    /** Verifies that order creation returns a confirmation with string order and customer IDs. */
    @Test
    @WithMockUser
    void createOrder_shouldCreateAndReturnOrderConfirmation() throws Exception {
        // Create test request objects
        CustomerRequest customerRequest = new CustomerRequest(
                "Test User",
                "test@example.com",
                "1234567890",
                "Test Address",
                null,
                null,
                null,
                null,
                null,
                BigDecimal.valueOf(5000));

        List<OrderItemRequest> items = List.of(
                new OrderItemRequest("PROD-1", 2, BigDecimal.valueOf(10.99)),
                new OrderItemRequest("PROD-2", 1, BigDecimal.valueOf(20.99)));

        Address address = new Address("123 Test St", "Apt 4", "Test City", "Test State", "12345", "Test Country");

        CreateOrderRequest createOrderRequest = new CreateOrderRequest(items, customerRequest, address);

        // Mock client responses
        when(orderServiceClient.createOrder(any(OrderRequestExternal.class))).thenReturn(orderConfirmation);

        // Perform test
        mockMvc.perform(post("/api/orders")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(createOrderRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId", is("123")))
                .andExpect(jsonPath("$.customerId", is("1")))
                .andExpect(jsonPath("$.status", is("NEW")));
    }

    @Test
    @WithMockUser
    void getOrder_shouldHandleErrorWhenServiceFails() throws Exception {
        String orderNumber = "ORDER-INVALID";
        when(orderServiceClient.getOrder(anyString()))
                .thenThrow(new HttpClientErrorException(HttpStatus.INTERNAL_SERVER_ERROR, "Service unavailable"));

        mockMvc.perform(get("/api/orders/{orderNumber}", orderNumber).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser
    void getOrders_shouldHandleErrorWhenServiceFails() throws Exception {
        when(orderServiceClient.getOrdersByCustomer(any(Long.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.INTERNAL_SERVER_ERROR, "Service unavailable"));

        mockMvc.perform(get("/api/orders").with(csrf())).andExpect(status().isInternalServerError());
    }

    /** Verifies that a failed customer lookup during order creation returns HTTP 400. */
    @Test
    @WithMockUser
    void createOrder_shouldHandleErrorWhenCustomerServiceFails() throws Exception {
        CustomerRequest customerRequest = new CustomerRequest(
                "Test User",
                "fail@example.com",
                "1234567890",
                "Test Address",
                null,
                null,
                null,
                null,
                null,
                BigDecimal.valueOf(5000));
        List<OrderItemRequest> items = List.of(new OrderItemRequest("PROD-FAIL", 1, BigDecimal.valueOf(99.99)));
        Address address = new Address("Fail St", "Apt 0", "Fail City", "Fail State", "00000", "Fail Country");
        CreateOrderRequest createOrderRequest = new CreateOrderRequest(items, customerRequest, address);

        when(customerServiceClient.getCustomerByEmail(anyString()))
                .thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND, "Customer not found"));

        mockMvc.perform(post("/api/orders")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(createOrderRequest)))
                .andExpect(status().isBadRequest());
    }

    /** Verifies that blank product codes and negative quantities or prices produce HTTP 400. */
    @Test
    @WithMockUser(username = "test-username")
    void createOrder_shouldRejectInvalidOrderItemRequest() throws Exception {
        CustomerRequest customerRequest = new CustomerRequest(
                "Test User",
                "test@example.com",
                "1234567890",
                "Test Address",
                null,
                null,
                null,
                null,
                null,
                BigDecimal.valueOf(5000));
        // Invalid order item: blank product code, negative quantity, negative price
        List<OrderItemRequest> items = List.of(new OrderItemRequest("", -1, BigDecimal.valueOf(-10.00)));
        Address address = new Address("Test St", "Apt 1", "Test City", "Test State", "12345", "Test Country");
        CreateOrderRequest createOrderRequest = new CreateOrderRequest(items, customerRequest, address);

        mockMvcTester
                .post()
                .uri("/api/orders")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(createOrderRequest))
                .assertThat()
                .hasStatus(HttpStatus.BAD_REQUEST);
    }
}

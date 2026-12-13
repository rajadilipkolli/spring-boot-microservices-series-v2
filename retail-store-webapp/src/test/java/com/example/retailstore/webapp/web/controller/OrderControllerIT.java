package com.example.retailstore.webapp.web.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import com.example.common.dto.PagedResult;
import com.example.retailstore.webapp.clients.customer.CustomerRequest;
import com.example.retailstore.webapp.clients.customer.CustomerResponse;
import com.example.retailstore.webapp.clients.order.Address;
import com.example.retailstore.webapp.clients.order.CreateOrderRequest;
import com.example.retailstore.webapp.clients.order.OrderConfirmationDTO;
import com.example.retailstore.webapp.clients.order.OrderItemRequest;
import com.example.retailstore.webapp.clients.order.OrderResponse;
import com.example.retailstore.webapp.common.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistration;

class OrderControllerIT extends AbstractIntegrationTest {

    private ClientRegistration clientRegistration() {
        return clientRegistrationRepository.findByRegistrationId("retailstore-webapp");
    }

    /** Verifies that an authenticated order request returns the confirmation from the order service. */
    @Test
    void testCreateOrder() {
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
                java.math.BigDecimal.ZERO);
        Address address = new Address("Line1", "Line2", "City", "State", "Zip", "Country");
        OrderItemRequest orderItemRequest = new OrderItemRequest("PROD001", 1, BigDecimal.TEN);
        CreateOrderRequest createOrderRequest =
                new CreateOrderRequest(Collections.singletonList(orderItemRequest), customerRequest, address);

        CustomerResponse customerResponse = new CustomerResponse(
                1L,
                "Test User",
                "test@example.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);
        OrderConfirmationDTO orderConfirmationDTO = new OrderConfirmationDTO(1L, 1L, "CONFIRMED");

        // Mock Customer Service
        gatewayServiceMock.stubFor(get(urlEqualTo("/payment-service/api/customers/by-email?email=test%40example.com"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(customerResponse))));

        // Mock Order Service
        gatewayServiceMock.stubFor(post(urlEqualTo("/order-service/api/orders"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.CREATED.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(orderConfirmationDTO))));

        mockMvcTester
                .post()
                .uri("/api/orders")
                .content(jsonMapper.writeValueAsString(createOrderRequest))
                .contentType(MediaType.APPLICATION_JSON)
                .with(csrf())
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "test@example.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(OrderConfirmationDTO.class)
                .usingRecursiveComparison()
                .isEqualTo(orderConfirmationDTO);
    }

    /**
     * Verifies that an authenticated customer can retrieve their order and its customer details.
     */
    @Test
    void testGetOrder() {
        OrderResponse orderResponse = new OrderResponse();
        orderResponse.setOrderId(1L);
        orderResponse.setCustomerId(2L);
        CustomerResponse customerResponse = new CustomerResponse(
                2L,
                "Test User",
                "testemail@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);
        orderResponse.setCustomer(customerResponse); // Set the customer in the expected response
        gatewayServiceMock.stubFor(
                get(urlEqualTo("/payment-service/api/customers/by-email?email=testemail%40gmail.com"))
                        .willReturn(aResponse()
                                .withStatus(HttpStatus.OK.value())
                                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                                .withBody(jsonMapper.writeValueAsString(customerResponse))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/1"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(orderResponse))));

        mockMvcTester
                .get()
                .uri("/api/orders/1")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "testemail@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(OrderResponse.class)
                .usingRecursiveComparison()
                .isEqualTo(orderResponse);
    }

    /**
     * Verifies order JSON deserialization, including delivery address, timestamp, prices, and items.
     */
    @Test
    void testGetOrderWithLiteralJsonFromOrderService() {
        String literalJsonResponse = """
                {
                  "orderId": 102,
                  "customerId": 405,
                  "status": "CONFIRMED",
                  "source": null,
                  "deliveryAddress": {
                    "addressLine1": "Apt. 668 05736 Feeney Brooks",
                    "addressLine2": "Port Salvatoreside",
                    "city": "WI 14512",
                    "state": "TS",
                    "zipCode": "500072",
                    "country": "India"
                  },
                  "createdDate": "2026-08-09T11:01:00.157888",
                  "totalPrice": 2199.98,
                  "items": [
                    {
                      "itemId": 202,
                      "productId": "P003",
                      "quantity": 1,
                      "productPrice": 1299.99,
                      "price": 1299.99
                    },
                    {
                      "itemId": 203,
                      "productId": "P002",
                      "quantity": 1,
                      "productPrice": 899.99,
                      "price": 899.99
                    }
                  ]
                }
                """;

        CustomerResponse customerResponse = new CustomerResponse(
                405L,
                "Test User",
                "testemail@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);

        gatewayServiceMock.stubFor(
                get(urlEqualTo("/payment-service/api/customers/by-email?email=testemail%40gmail.com"))
                        .willReturn(aResponse()
                                .withStatus(HttpStatus.OK.value())
                                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                                .withBody(jsonMapper.writeValueAsString(customerResponse))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/102"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(literalJsonResponse)));

        mockMvcTester
                .get()
                .uri("/api/orders/102")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "testemail@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(OrderResponse.class)
                .satisfies(res -> {
                    assertThat(res.getOrderId()).isEqualTo(102L);
                    assertThat(res.getCustomerId()).isEqualTo(405L);
                    assertThat(res.getTotalPrice()).isEqualByComparingTo(new BigDecimal("2199.98"));
                    assertThat(res.getStatus()).isEqualTo("CONFIRMED");
                    assertThat(res.getCreatedDate()).isEqualTo(Instant.parse("2026-08-09T11:01:00.157888Z"));
                    assertThat(res.getDeliveryAddress().addressLine1()).isEqualTo("Apt. 668 05736 Feeney Brooks");
                    assertThat(res.getDeliveryAddress().addressLine2()).isEqualTo("Port Salvatoreside");
                    assertThat(res.getDeliveryAddress().city()).isEqualTo("WI 14512");
                    assertThat(res.getDeliveryAddress().state()).isEqualTo("TS");
                    assertThat(res.getDeliveryAddress().zipCode()).isEqualTo("500072");
                    assertThat(res.getDeliveryAddress().country()).isEqualTo("India");
                    assertThat(res.getItems()).hasSize(2);
                    assertThat(res.getItems().get(0).itemId()).isEqualTo(202L);
                    assertThat(res.getItems().get(0).price()).isEqualByComparingTo(new BigDecimal("1299.99"));
                    assertThat(res.getItems().get(1).itemId()).isEqualTo(203L);
                    assertThat(res.getItems().get(1).price()).isEqualByComparingTo(new BigDecimal("899.99"));
                });
    }

    @ParameterizedTest
    @CsvSource({
        "2026-08-09T11:01:00.157888, 2026-08-09T11:01:00.157888Z",
        "2026-08-09T11:01:00.157888Z, 2026-08-09T11:01:00.157888Z",
        "2026-08-09T16:31:00.157888+05:30, 2026-08-09T11:01:00.157888Z"
    })
    void testGetOrderWithVariousTimestampFormats(String inputCreatedDate, String expectedInstant) {
        String literalJsonResponse = """
                {
                  "orderId": 103,
                  "customerId": 405,
                  "status": "CONFIRMED",
                  "source": null,
                  "deliveryAddress": {
                    "addressLine1": "Apt. 668 05736 Feeney Brooks",
                    "addressLine2": "Port Salvatoreside",
                    "city": "WI 14512",
                    "state": "TS",
                    "zipCode": "500072",
                    "country": "India"
                  },
                  "createdDate": "%s",
                  "totalPrice": 2199.98,
                  "items": []
                }
                """.formatted(inputCreatedDate);

        CustomerResponse customerResponse = new CustomerResponse(
                405L,
                "Test User",
                "testemail@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.ZERO);

        gatewayServiceMock.stubFor(
                get(urlEqualTo("/payment-service/api/customers/by-email?email=testemail%40gmail.com"))
                        .willReturn(aResponse()
                                .withStatus(HttpStatus.OK.value())
                                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                                .withBody(jsonMapper.writeValueAsString(customerResponse))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/103"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(literalJsonResponse)));

        mockMvcTester
                .get()
                .uri("/api/orders/103")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "testemail@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(OrderResponse.class)
                .satisfies(res -> {
                    assertThat(res.getOrderId()).isEqualTo(103L);
                    assertThat(res.getCreatedDate()).isEqualTo(Instant.parse(expectedInstant));
                });
    }

    @Test
    void testGetOrdersReturnsUtcDesignatedListValue() {
        OrderResponse orderResponse = new OrderResponse();
        orderResponse.setOrderId(104L);
        orderResponse.setCustomerId(405L);
        orderResponse.setStatus("CONFIRMED");
        orderResponse.setCreatedDate(Instant.parse("2026-08-09T11:01:00.157888Z"));

        PagedResult<OrderResponse> pagedResult =
                new PagedResult<>(List.of(orderResponse), 1L, 1, 1, true, true, false, false);

        CustomerResponse customerResponse = new CustomerResponse(
                405L,
                "Test User",
                "testemail@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                BigDecimal.ZERO);

        gatewayServiceMock.stubFor(
                get(urlEqualTo("/payment-service/api/customers/by-email?email=testemail%40gmail.com"))
                        .willReturn(aResponse()
                                .withStatus(HttpStatus.OK.value())
                                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                                .withBody(jsonMapper.writeValueAsString(customerResponse))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/customer/405"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(pagedResult))));

        mockMvcTester
                .get()
                .uri("/api/orders")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "testemail@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .extractingPath("$.data[0].createdDate")
                .asString()
                .isEqualTo("2026-08-09T11:01:00.157888Z");
    }

    /**
     * Verifies that a customer with no orders receives an empty page with consistent pagination metadata.
     */
    @Test
    void testGetOrders() {
        PagedResult<OrderResponse> pagedResult =
                new PagedResult<>(Collections.emptyList(), 0L, 1, 0, true, true, false, false);

        CustomerResponse customerResponse = new CustomerResponse(
                4L,
                "Empty User",
                "empty@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);

        gatewayServiceMock.stubFor(get(urlEqualTo("/payment-service/api/customers/by-email?email=empty%40gmail.com"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(customerResponse))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/customer/4"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(pagedResult))));

        mockMvcTester
                .get()
                .uri("/api/orders")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "empty@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .hasContentType(MediaType.APPLICATION_JSON)
                .bodyJson()
                .convertTo(PagedResult.class)
                .satisfies(response -> {
                    assertThat(response.data()).isEmpty();
                    assertThat(response.totalElements()).isZero();
                    assertThat(response.pageNumber()).isEqualTo(1);
                    assertThat(response.totalPages()).isZero();
                    assertThat(response.isFirst()).isTrue();
                    assertThat(response.isLast()).isTrue();
                    assertThat(response.hasNext()).isFalse();
                    assertThat(response.hasPrevious()).isFalse();
                });
    }

    /** Verifies that another customer's order is hidden behind an HTTP 404 response. */
    @Test
    void testGetOrder_Forbidden() {
        OrderResponse orderResponse = new OrderResponse();
        orderResponse.setOrderId(1L);
        orderResponse.setCustomerId(2L);
        CustomerResponse orderCustomer = new CustomerResponse(
                2L,
                "Test User",
                "testemail@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);
        orderResponse.setCustomer(orderCustomer);

        CustomerResponse loggedInCustomer = new CustomerResponse(
                3L,
                "Other User",
                "other@gmail.com",
                "1234567890",
                "Test Address",
                "Test Building",
                "Test City",
                "Test State",
                "12345",
                "Test Country",
                java.math.BigDecimal.ZERO);

        gatewayServiceMock.stubFor(get(urlEqualTo("/payment-service/api/customers/by-email?email=other%40gmail.com"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(loggedInCustomer))));

        gatewayServiceMock.stubFor(get(urlEqualTo("/order-service/api/orders/1"))
                .willReturn(aResponse()
                        .withStatus(HttpStatus.OK.value())
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(jsonMapper.writeValueAsString(orderResponse))));

        mockMvcTester
                .get()
                .uri("/api/orders/1")
                .with(oidcLogin()
                        .clientRegistration(clientRegistration())
                        .idToken(token -> token.claim("tenant_id", "default").claim("email", "other@gmail.com")))
                .assertThat()
                .hasStatus(HttpStatus.NOT_FOUND);
    }
}

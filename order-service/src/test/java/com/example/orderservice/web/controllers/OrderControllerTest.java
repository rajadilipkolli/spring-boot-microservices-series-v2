/***
<p>
    Licensed under MIT License Copyright (c) 2021-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.web.controllers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.common.dto.PagedResult;
import com.example.orderservice.entities.Order;
import com.example.orderservice.exception.OrderNotFoundException;
import com.example.orderservice.model.Address;
import com.example.orderservice.model.request.OrderItemRequest;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderItemResponse;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.services.OrderGeneratorService;
import com.example.orderservice.services.OrderService;
import com.example.orderservice.utils.AppConstants;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = OrderController.class)
@ActiveProfiles(AppConstants.PROFILE_TEST)
class OrderControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private OrderService orderService;

    @MockitoBean private OrderGeneratorService orderGeneratorService;

    @Autowired private JsonMapper jsonMapper;

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 10_001})
    void shouldRejectInvalidGenerationBatchSize(int batchSize) throws Exception {
        mockMvc.perform(
                        post("/api/orders/generate?batchSize=" + batchSize)
                                .header("Idempotency-Key", "test-batch-123"))
                .andExpect(status().isBadRequest());

        verifyNoMoreInteractions(orderGeneratorService);
    }

    /** Verifies that listing orders returns paginated order details with string customer IDs. */
    @Test
    void shouldFetchAllOrders() throws Exception {

        List<OrderResponse> orderResponseList = new ArrayList<>();
        orderResponseList.add(
                new OrderResponse(
                        null,
                        1L,
                        "NEW",
                        "",
                        new Address(
                                "Junit Address1",
                                "AddressLine2",
                                "city",
                                "state",
                                "zipCode",
                                "country"),
                        Instant.now(),
                        BigDecimal.TEN,
                        new ArrayList<>()));
        orderResponseList.add(
                new OrderResponse(
                        null,
                        1L,
                        "NEW",
                        "",
                        new Address(
                                "Junit Address1",
                                "AddressLine2",
                                "city",
                                "state",
                                "zipCode",
                                "country"),
                        Instant.now(),
                        BigDecimal.TEN,
                        new ArrayList<>()));
        orderResponseList.add(
                new OrderResponse(
                        null,
                        1L,
                        "NEW",
                        "",
                        new Address(
                                "Junit Address1",
                                "AddressLine2",
                                "city",
                                "state",
                                "zipCode",
                                "country"),
                        Instant.now(),
                        BigDecimal.TEN,
                        new ArrayList<>()));
        Page<OrderResponse> page = new PageImpl<>(orderResponseList);
        PagedResult<OrderResponse> orderResponsePagedResult =
                new PagedResult<>(page, orderResponseList);

        given(orderService.findAllOrders(PageRequest.of(0, 10, Sort.by("id"))))
                .willReturn(orderResponsePagedResult);

        this.mockMvc
                .perform(get("/api/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size()", is(8)))
                .andExpect(jsonPath("$.data.size()", is(orderResponseList.size())))
                .andExpect(jsonPath("$.totalElements", is(3)))
                .andExpect(jsonPath("$.pageNumber", is(1)))
                .andExpect(jsonPath("$.totalPages", is(1)))
                .andExpect(jsonPath("$.isFirst", is(true)))
                .andExpect(jsonPath("$.isLast", is(true)))
                .andExpect(jsonPath("$.hasNext", is(false)))
                .andExpect(jsonPath("$.hasPrevious", is(false)))
                // Enhanced assertions for data structure verification
                .andExpect(jsonPath("$.data[0].customerId", is("1")))
                .andExpect(jsonPath("$.data[0].status", is("NEW")))
                .andExpect(jsonPath("$.data[0].source", is("")))
                .andExpect(jsonPath("$.data[0].deliveryAddress", notNullValue()))
                .andExpect(jsonPath("$.data[0].deliveryAddress.addressLine1", is("Junit Address1")))
                .andExpect(jsonPath("$.data[0].deliveryAddress.city", is("city")))
                .andExpect(jsonPath("$.data[0].createdDate", notNullValue()))
                .andExpect(jsonPath("$.data[0].totalPrice").value(10));
    }

    @ParameterizedTest
    @CsvSource({
        "pageNo=2&pageSize=5&sortBy=createdDate&sortDir=desc, 2, 5, createdDate, DESC",
        "pageNo=3, 3, 10, id, ASC",
        "pageSize=7&sortDir=desc, 0, 7, id, DESC",
        "sortBy=customerId, 0, 10, customerId, ASC",
        "page=2&size=5, 2, 5, id, ASC",
        "page=1&size=4&pageNo=3&pageSize=7, 1, 4, id, ASC",
        "size=3000, 0, 2000, id, ASC"
    })
    void shouldPreservePaginationParameters(
            String query, int page, int size, String property, Sort.Direction direction)
            throws Exception {
        Pageable expected = PageRequest.of(page, size, Sort.by(direction, property));
        given(orderService.findAllOrders(expected))
                .willReturn(new PagedResult<>(Page.empty(expected), List.of()));

        mockMvc.perform(get("/api/orders?" + query)).andExpect(status().isOk());

        verify(orderService).findAllOrders(expected);
    }

    @Test
    void shouldPreserveMultipleSortOrdersAndPreferModernSort() throws Exception {
        Pageable expected =
                PageRequest.of(2, 5, Sort.by(Sort.Order.desc("createdDate"), Sort.Order.asc("id")));
        given(orderService.findAllOrders(expected))
                .willReturn(new PagedResult<>(Page.empty(expected), List.of()));

        mockMvc.perform(
                        get("/api/orders")
                                .param("page", "2")
                                .param("size", "5")
                                .param("sort", "createdDate,desc", "id,asc")
                                .param("sortBy", "unsupported")
                                .param("sortDir", "desc"))
                .andExpect(status().isOk());

        verify(orderService).findAllOrders(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "id",
                "customerId",
                "status",
                "source",
                "version",
                "createdBy",
                "createdDate",
                "lastModifiedBy",
                "lastModifiedDate"
            })
    void shouldAcceptAllowedSortProperties(String property) throws Exception {
        Pageable expected = PageRequest.of(0, 10, Sort.by(property));
        given(orderService.findAllOrders(expected))
                .willReturn(new PagedResult<>(Page.empty(expected), List.of()));

        mockMvc.perform(get("/api/orders").param("sort", property)).andExpect(status().isOk());
        mockMvc.perform(get("/api/orders").param("sortBy", property)).andExpect(status().isOk());

        verify(orderService, times(2)).findAllOrders(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "sort=unsupported,asc",
                "sortBy=unsupported",
                "sort=id,asc&sort=unsupported,desc",
                "sort=unsupported,asc&sortBy=id",
                "sort=items.id,asc",
                "sortBy=deliveryAddress.city"
            })
    void shouldRejectUnsupportedSortPropertiesBeforeCallingService(String query) throws Exception {
        mockMvc.perform(get("/api/orders?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title", is("Invalid Request")));

        verifyNoInteractions(orderService);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "page=-1",
                "size=0",
                "size=-1",
                "pageNo=-1",
                "pageSize=0",
                "pageSize=-1",
                "page=1&pageNo=-1",
                "page=invalid",
                "size=2147483648"
            })
    void shouldRejectInvalidPaginationBeforeCallingService(String query) throws Exception {
        mockMvc.perform(get("/api/orders?" + query)).andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);
    }

    @Nested
    @DisplayName("find methods")
    class Find {

        /**
         * Verifies that order lookup returns order details with order and customer IDs encoded as
         * strings.
         */
        @Test
        void shouldFindOrderById() throws Exception {
            Long orderId = 1L;
            Instant testDateTime = Instant.now();
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "",
                            getDeliveryAddress(),
                            testDateTime,
                            BigDecimal.TEN,
                            new ArrayList<>());
            given(orderService.findOrderByIdAsResponse(orderId))
                    .willReturn(Optional.of(orderResponse));

            mockMvc.perform(get("/api/orders/{id}", orderId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderId", is(orderResponse.orderId().toString())))
                    .andExpect(jsonPath("$.customerId", is(orderResponse.customerId().toString())))
                    .andExpect(jsonPath("$.status", is(orderResponse.status())))
                    .andExpect(jsonPath("$.source", is(orderResponse.source())))
                    .andExpect(jsonPath("$.deliveryAddress", notNullValue()))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine1", is("Junit Address1")))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine2", is("AddressLine2")))
                    .andExpect(jsonPath("$.deliveryAddress.city", is("city")))
                    .andExpect(jsonPath("$.deliveryAddress.state", is("state")))
                    .andExpect(jsonPath("$.deliveryAddress.zipCode", is("zipCode")))
                    .andExpect(jsonPath("$.deliveryAddress.country", is("country")))
                    .andExpect(jsonPath("$.createdDate", notNullValue()))
                    .andExpect(jsonPath("$.totalPrice").value(is(10)))
                    .andExpect(jsonPath("$.items", notNullValue()))
                    .andExpect(jsonPath("$.items", hasSize(0)));
        }

        private Address getDeliveryAddress() {
            return new Address(
                    "Junit Address1", "AddressLine2", "city", "state", "zipCode", "country");
        }

        /** Verifies that delayed order lookup waits before returning an order with a string ID. */
        @Test
        void shouldRespectDelayParameter() throws Exception {
            Long orderId = 1L;
            Instant testDateTime = Instant.now();
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "",
                            getDeliveryAddress(),
                            testDateTime,
                            BigDecimal.TEN,
                            new ArrayList<>());
            given(orderService.findOrderByIdAsResponse(orderId))
                    .willReturn(Optional.of(orderResponse));

            long startTime = System.nanoTime();
            mockMvc.perform(get("/api/orders/{id}", orderId).param("delay", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderId", is("1")));
            long duration = (System.nanoTime() - startTime) / 1_000_000; // Convert to milliseconds

            assertThat(duration).isGreaterThanOrEqualTo(900);
            verify(orderService).findOrderByIdAsResponse(orderId);
        }

        @Test
        void shouldReturn404WhenFetchingNonExistingOrder() throws Exception {
            Long orderId = 1L;
            given(orderService.findOrderByIdAsResponse(orderId)).willReturn(Optional.empty());

            mockMvc.perform(get("/api/orders/{id}", orderId))
                    .andExpect(status().isNotFound())
                    .andExpect(
                            header().string(
                                            "Content-Type",
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type", is("https://api.microservices.com/errors/not-found")))
                    .andExpect(jsonPath("$.title", is("Order Not Found")))
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(
                            jsonPath("$.detail")
                                    .value("Order with Id %d not found".formatted(orderId)));
        }
    }

    @Nested
    @DisplayName("save methods")
    class Save {
        /**
         * Verifies that order creation returns the initial order details with a string customer ID.
         */
        @Test
        void shouldCreateNewOrder() throws Exception {

            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));
            OrderItemResponse orderItemDto =
                    new OrderItemResponse(
                            2L, "Product1", 10, BigDecimal.TEN, BigDecimal.valueOf(100));
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "",
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"),
                            Instant.now(),
                            BigDecimal.TEN,
                            List.of(orderItemDto));
            given(orderService.saveOrder(any(OrderRequest.class))).willReturn(orderResponse);

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.orderId", notNullValue()))
                    .andExpect(jsonPath("$.customerId", is(orderResponse.customerId().toString())))
                    .andExpect(jsonPath("$.status", is("NEW")))
                    .andExpect(jsonPath("$.source", is("")))
                    .andExpect(jsonPath("$.createdDate", notNullValue()))
                    .andExpect(jsonPath("$.totalPrice").value(is(10)))
                    .andExpect(jsonPath("$.items.size()", is(1)))
                    .andExpect(jsonPath("$.items[0].itemId", is("2")))
                    .andExpect(jsonPath("$.items[0].productId", is("Product1")))
                    .andExpect(jsonPath("$.items[0].quantity", is(10)))
                    .andExpect(jsonPath("$.items[0].price").value(is(100)))
                    .andExpect(jsonPath("$.items[0].productPrice").value(is(10)))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine1", is("Junit Address1")))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine2", is("AddressLine2")))
                    .andExpect(jsonPath("$.deliveryAddress.city", is("city")))
                    .andExpect(jsonPath("$.deliveryAddress.state", is("state")))
                    .andExpect(jsonPath("$.deliveryAddress.zipCode", is("zipCode")))
                    .andExpect(jsonPath("$.deliveryAddress.country", is("country")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\t"})
        void shouldTreatBlankIdempotencyKeyAsAbsent(String idempotencyKey) throws Exception {
            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 1, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));
            given(orderService.saveOrder(any(OrderRequest.class)))
                    .willReturn(OrderResponse.emptyResponse(1L));

            mockMvc.perform(
                            post("/api/orders")
                                    .header("Idempotency-Key", idempotencyKey)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isCreated());

            verify(orderService).saveOrder(any(OrderRequest.class));
            verifyNoMoreInteractions(orderService);
        }

        @Test
        void shouldFailCreatingNewOrder() throws Exception {

            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            new ArrayList<>(),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(
                            header().string(
                                            HttpHeaders.CONTENT_TYPE,
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations", hasSize(1)))
                    .andExpect(jsonPath("$.violations[0].field", is("items")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message", is("Order without items not valid")))
                    .andReturn();
        }

        @Test
        void shouldReturn400WhenCreateNewOrderWithoutCustomerId() throws Exception {
            OrderRequest orderRequest =
                    new OrderRequest(
                            0L,
                            List.of(new OrderItemRequest("P001", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));

            mockMvc.perform(
                            post("/api/orders")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isBadRequest())
                    .andExpect(
                            header().string(
                                            HttpHeaders.CONTENT_TYPE,
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type",
                                    is("https://api.microservices.com/errors/validation-error")))
                    .andExpect(jsonPath("$.title", is("Constraint Violation")))
                    .andExpect(jsonPath("$.status", is(400)))
                    .andExpect(jsonPath("$.detail", is("Invalid request content.")))
                    //                    .andExpect(jsonPath("$.instance", is("/api/orders")))
                    .andExpect(jsonPath("$.violations", hasSize(1)))
                    .andExpect(jsonPath("$.violations[0].field", is("customerId")))
                    .andExpect(
                            jsonPath(
                                    "$.violations[0].message", is("CustomerId should be positive")))
                    .andReturn();
        }
    }

    @Nested
    @DisplayName("update methods")
    class Update {
        /** Verifies that updating an order returns its string ID and updated delivery address. */
        @Test
        void shouldUpdateOrder() throws Exception {

            OrderRequest orderRequest =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));

            Instant testDateTime = Instant.now();
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "",
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"),
                            testDateTime,
                            BigDecimal.TEN,
                            new ArrayList<>());

            given(orderService.findOrderById(1L)).willReturn(Optional.of(new Order()));
            given(orderService.updateOrder(eq(orderRequest), any(Order.class)))
                    .willReturn(orderResponse);

            mockMvc.perform(
                            put("/api/orders/{id}", 1L)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(orderRequest)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderId", is("1")))
                    .andExpect(jsonPath("$.customerId", is(orderResponse.customerId().toString())))
                    .andExpect(jsonPath("$.status", is("NEW")))
                    .andExpect(jsonPath("$.source", is("")))
                    .andExpect(jsonPath("$.createdDate", notNullValue()))
                    .andExpect(jsonPath("$.totalPrice").value(is(10)))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine1", is("Junit Address1")))
                    .andExpect(jsonPath("$.deliveryAddress.addressLine2", is("AddressLine2")))
                    .andExpect(jsonPath("$.deliveryAddress.city", is("city")))
                    .andExpect(jsonPath("$.deliveryAddress.state", is("state")))
                    .andExpect(jsonPath("$.deliveryAddress.zipCode", is("zipCode")))
                    .andExpect(jsonPath("$.deliveryAddress.country", is("country")));
        }

        @Test
        void shouldReturn404WhenUpdatingNonExistingOrder() throws Exception {
            Long orderId = 1L;
            given(orderService.findOrderById(orderId)).willReturn(Optional.empty());
            OrderRequest order =
                    new OrderRequest(
                            1L,
                            List.of(new OrderItemRequest("Product1", 10, BigDecimal.TEN)),
                            new Address(
                                    "Junit Address1",
                                    "AddressLine2",
                                    "city",
                                    "state",
                                    "zipCode",
                                    "country"));

            mockMvc.perform(
                            put("/api/orders/{id}", orderId)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(jsonMapper.writeValueAsString(order)))
                    .andExpect(status().isNotFound())
                    .andExpect(
                            header().string(
                                            "Content-Type",
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type", is("https://api.microservices.com/errors/not-found")))
                    .andExpect(jsonPath("$.title", is("Order Not Found")))
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(
                            jsonPath("$.detail")
                                    .value("Order with Id %d not found".formatted(orderId)));
        }
    }

    @Nested
    @DisplayName("delete methods")
    class Delete {
        @Test
        void shouldDeleteOrder() throws Exception {
            Long orderId = 1L;
            doNothing().when(orderService).deleteOrderById(orderId);

            mockMvc.perform(delete("/api/orders/{id}", orderId)).andExpect(status().isAccepted());

            // Verify that the service method was called with the correct ID
            verify(orderService).deleteOrderById(orderId);
            verifyNoMoreInteractions(orderService);
        }

        @Test
        void shouldReturn404WhenDeletingNonExistingOrder() throws Exception {
            Long orderId = 1L;
            doThrow(new OrderNotFoundException(orderId))
                    .when(orderService)
                    .deleteOrderById(orderId);

            mockMvc.perform(delete("/api/orders/{id}", orderId))
                    .andExpect(status().isNotFound())
                    .andExpect(
                            header().string(
                                            "Content-Type",
                                            is(MediaType.APPLICATION_PROBLEM_JSON_VALUE)))
                    .andExpect(
                            jsonPath(
                                    "$.type", is("https://api.microservices.com/errors/not-found")))
                    .andExpect(jsonPath("$.title", is("Order Not Found")))
                    .andExpect(jsonPath("$.status", is(404)))
                    .andExpect(
                            jsonPath("$.detail")
                                    .value("Order with Id %d not found".formatted(orderId)));
        }
    }

    @Nested
    @DisplayName("search methods")
    class Search {

        /**
         * Verifies that blank search terms return HTTP 400 without invoking the service.
         *
         * @param term empty or whitespace-only search text
         * @throws Exception if the mock HTTP request fails
         */
        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\t\n"})
        void shouldRejectBlankSearchTerms(String term) throws Exception {
            mockMvc.perform(request(HttpMethod.QUERY, "/api/orders/search").param("term", term))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(orderService);
        }

        /**
         * Verifies that out-of-range similarity thresholds return HTTP 400 without invoking the
         * service.
         *
         * @param threshold similarity cutoff outside the allowed range
         * @throws Exception if the mock HTTP request fails
         */
        @ParameterizedTest
        @ValueSource(strings = {"-0.1", "1.1"})
        void shouldRejectInvalidSimilarityThresholds(String threshold) throws Exception {
            mockMvc.perform(
                            request(HttpMethod.QUERY, "/api/orders/search")
                                    .param("term", "web")
                                    .param("mode", "similarity")
                                    .param("threshold", threshold))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(orderService);
        }

        /**
         * Verifies keyword search parameter binding and serialization of the service result.
         *
         * @throws Exception if the mock HTTP request fails
         */
        @Test
        void shouldSearchOrders() throws Exception {
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "WEB",
                            new Address(
                                    "Address1", "Address2", "city", "state", "zipCode", "country"),
                            Instant.now(),
                            BigDecimal.TEN,
                            List.of());

            PagedResult<OrderResponse> pagedResult =
                    new PagedResult<>(List.of(orderResponse), 1, 1, 1, true, true, false, false);

            given(
                            orderService.searchOrders(
                                    eq("term"),
                                    eq("keyword"),
                                    isNull(),
                                    isNull(),
                                    isNull(),
                                    any(Pageable.class)))
                    .willReturn(pagedResult);

            mockMvc.perform(
                            request(HttpMethod.QUERY, "/api/orders/search")
                                    .param("term", "term")
                                    .param("mode", "keyword")
                                    .param("page", "0")
                                    .param("size", "10"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].orderId", is("1")))
                    .andExpect(jsonPath("$.data[0].source", is("WEB")))
                    .andExpect(jsonPath("$.totalElements", is(1)));
        }

        /**
         * Verifies similarity search parameter binding, including the threshold, and result
         * serialization.
         *
         * @throws Exception if the mock HTTP request fails
         */
        @Test
        void shouldSearchOrdersBySimilarity() throws Exception {
            OrderResponse orderResponse =
                    new OrderResponse(
                            1L,
                            1L,
                            "NEW",
                            "WEB",
                            new Address(
                                    "Address1", "Address2", "city", "state", "zipCode", "country"),
                            Instant.now(),
                            BigDecimal.TEN,
                            List.of());

            PagedResult<OrderResponse> pagedResult =
                    new PagedResult<>(List.of(orderResponse), 1, 1, 1, true, true, false, false);

            given(
                            orderService.searchOrders(
                                    eq("term"),
                                    eq("similarity"),
                                    isNull(),
                                    isNull(),
                                    eq(0.3),
                                    any(Pageable.class)))
                    .willReturn(pagedResult);

            mockMvc.perform(
                            request(HttpMethod.QUERY, "/api/orders/search")
                                    .param("term", "term")
                                    .param("mode", "similarity")
                                    .param("threshold", "0.3")
                                    .param("page", "0")
                                    .param("size", "10"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].orderId", is("1")))
                    .andExpect(jsonPath("$.data[0].source", is("WEB")))
                    .andExpect(jsonPath("$.totalElements", is(1)));
        }
    }
}

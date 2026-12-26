/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice.repositories;

import static com.example.orderservice.utils.AppConstants.PROFILE_TEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
import com.example.orderservice.config.AuditConfiguration;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.model.Address;
import com.example.orderservice.util.TestData;
import io.github.rajadilipkolli.common.test.CommonPostgresqlContainersConfig;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.quickperf.sql.annotation.AllowDuplicateSelects;
import org.quickperf.sql.annotation.AllowInlinedParameters;
import org.quickperf.sql.annotation.AllowNPlusOneSelects;
import org.quickperf.sql.annotation.AllowStatements;
import org.quickperf.sql.annotation.ExpectJdbcBatching;
import org.quickperf.sql.annotation.ExpectMaxSelect;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@ActiveProfiles({PROFILE_TEST})
@Import({CommonPostgresqlContainersConfig.class, AuditConfiguration.class})
@ImportAutoConfiguration(TenantDataAutoConfiguration.class)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate"})
@ExpectJdbcBatching
class OrderRepositoryTest {

    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderSearchRepository orderSearchRepository;
    @Autowired private OrderItemRepository orderItemRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        this.orderItemRepository.deleteAllInBatch();
        this.orderRepository.deleteAllInBatch();
    }

    @Test
    void findAllOrders() {
        // Arrange - Create test data with unique identifiable information
        List<Order> orderList = new ArrayList<>();
        for (int i = 0; i <= 15; i++) {
            Order order = TestData.getOrder();
            // Set unique customer ID for verification later
            order.setCustomerId(100L + i);
            orderList.add(order);
        }
        this.orderRepository.saveAll(orderList);

        // create Pageable instance
        Pageable pageable = PageRequest.of(1, 5, Sort.by("id").ascending());

        // Act - Fetch orders with pagination
        Page<Long> page = this.orderRepository.findAllOrders(pageable);

        // Assert - Verify pagination metadata
        assertThat(page).isNotNull();
        assertThat(page.getTotalElements()).isEqualTo(16);
        assertThat(page.getTotalPages()).isEqualTo(4);
        assertThat(page.getNumber()).isEqualTo(1);
        assertThat(page.isFirst()).isFalse();
        assertThat(page.isLast()).isFalse();
        assertThat(page.hasNext()).isTrue();
        assertThat(page.hasPrevious()).isTrue();
        assertThat(page.getNumberOfElements()).isEqualTo(5);

        // Verify content
        assertThat(page.getContent()).isNotEmpty().hasSize(5).doesNotContainNull();

        // Verify sort order by retrieving all orders and checking IDs
        List<Order> allOrdersSorted = orderRepository.findAll(Sort.by("id").ascending());

        // Expected IDs on page 1 (0-indexed) with pageSize 5 should be elements 5-9
        List<Long> expectedIds =
                allOrdersSorted.stream().skip(5).limit(5).map(Order::getId).toList();

        assertThat(page.getContent()).containsExactlyElementsOf(expectedIds).isSorted();

        // Verify we can fetch the actual orders using the IDs
        List<Order> fetchedOrders = orderRepository.findAllById(page.getContent());
        assertThat(fetchedOrders).hasSize(5);

        // Verify each fetched order matches one of our created orders
        for (Order fetchedOrder : fetchedOrders) {
            assertThat(fetchedOrder.getCustomerId())
                    .isGreaterThanOrEqualTo(100L)
                    .isLessThanOrEqualTo(115L);
        }
    }

    @Test
    @AllowNPlusOneSelects(comment = "Three independent customer lookups")
    @ExpectMaxSelect(4) // Three customer lookups and one total count
    void findOrdersByCustomerId() {
        // Arrange - Create multiple orders with specific customer IDs
        Long customerId1 = 1001L;
        Long customerId2 = 1002L;

        // Create 3 orders for customerId1
        for (int i = 0; i < 3; i++) {
            Order order = TestData.getOrder();
            order.setCustomerId(customerId1);
            this.orderRepository.save(order);
        }

        // Create 2 orders for customerId2
        for (int i = 0; i < 2; i++) {
            Order order = TestData.getOrder();
            order.setCustomerId(customerId2);
            this.orderRepository.save(order);
        } // Act & Assert - Verify orders for customerId1
        Page<Order> customer1OrdersPage =
                this.orderRepository.findByCustomerId(customerId1, Pageable.unpaged());
        List<Order> customer1Orders = customer1OrdersPage.getContent();
        assertThat(customer1Orders)
                .isNotNull()
                .hasSize(3)
                .allMatch(order -> order.getCustomerId().equals(customerId1));

        // Verify orders for customerId2
        Page<Order> customer2OrdersPage =
                this.orderRepository.findByCustomerId(customerId2, Pageable.unpaged());
        List<Order> customer2Orders = customer2OrdersPage.getContent();
        assertThat(customer2Orders)
                .isNotNull()
                .hasSize(2)
                .allMatch(order -> order.getCustomerId().equals(customerId2));

        // Verify no orders for non-existent customer
        Page<Order> nonExistentCustomerOrdersPage =
                this.orderRepository.findByCustomerId(9999L, Pageable.unpaged());
        List<Order> nonExistentCustomerOrders = nonExistentCustomerOrdersPage.getContent();
        assertThat(nonExistentCustomerOrders).isEmpty();

        // Verify total order count
        long totalOrders = this.orderRepository.count();
        assertThat(totalOrders).isEqualTo(5);
    }

    @Nested
    class Search {
        /**
         * Verifies keyword matches in city and source fields and an empty result for an unmatched
         * term.
         */
        @Test
        @AllowNPlusOneSelects(comment = "Independent searches for three keywords")
        @ExpectMaxSelect(3)
        void searchOrdersByKeyword() {
            Order order1 = TestData.getOrder();
            order1.setSource("WEB");
            order1.setDeliveryAddress(
                    new Address(
                            order1.getDeliveryAddress().addressLine1(),
                            order1.getDeliveryAddress().addressLine2(),
                            "New York",
                            order1.getDeliveryAddress().state(),
                            order1.getDeliveryAddress().zipCode(),
                            order1.getDeliveryAddress().country()));
            orderRepository.save(order1);

            Order order2 = TestData.getOrder();
            order2.setSource("MOBILE");
            order2.setDeliveryAddress(
                    new Address(
                            order2.getDeliveryAddress().addressLine1(),
                            order2.getDeliveryAddress().addressLine2(),
                            "Los Angeles",
                            order2.getDeliveryAddress().state(),
                            order2.getDeliveryAddress().zipCode(),
                            order2.getDeliveryAddress().country()));
            orderRepository.save(order2);

            Page<Long> results =
                    orderSearchRepository.searchOrdersByKeyword(
                            "York", null, null, PageRequest.of(0, 10));
            assertThat(results.getContent()).containsExactly(order1.getId());

            results =
                    orderSearchRepository.searchOrdersByKeyword(
                            "mob", null, null, PageRequest.of(0, 10));
            assertThat(results.getContent()).containsExactly(order2.getId());

            results =
                    orderSearchRepository.searchOrdersByKeyword(
                            "nomatch", null, null, PageRequest.of(0, 10));
            assertThat(results.getContent()).isEmpty();
        }

        /**
         * Verifies default ID ordering for paged and unpaged searches and explicit descending
         * sorting.
         */
        @Test
        @AllowNPlusOneSelects(comment = "Reads three pages in each sort direction")
        @AllowDuplicateSelects(comment = "Each full page also runs the same count query")
        @ExpectMaxSelect(13) // Six page reads, six counts, and one unpaged search
        void keywordPagesUseIdOrderAndRespectDescendingSort() {
            List<Long> ids =
                    orderRepository
                            .saveAll(
                                    List.of(
                                            TestData.getOrder(),
                                            TestData.getOrder(),
                                            TestData.getOrder()))
                            .stream()
                            .map(Order::getId)
                            .sorted()
                            .toList();

            for (int page = 0; page < ids.size(); page++) {
                Page<Long> results =
                        orderSearchRepository.searchOrdersByKeyword(
                                "Product", null, null, PageRequest.of(page, 1));
                assertThat(results.getContent()).containsExactly(ids.get(page));
                assertThat(results.getTotalElements()).isEqualTo(ids.size());
                Page<Long> descending =
                        orderSearchRepository.searchOrdersByKeyword(
                                "Product",
                                null,
                                null,
                                PageRequest.of(page, 1, Sort.by("id").descending()));
                assertThat(descending.getContent()).containsExactly(ids.get(ids.size() - page - 1));
            }
            assertThat(
                            orderSearchRepository
                                    .searchOrdersByKeyword(
                                            "Product", null, null, Pageable.unpaged())
                                    .getContent())
                    .containsExactlyElementsOf(ids);
        }

        /**
         * Verifies that keyword searches reject unsupported sort properties and case-insensitive
         * sorting.
         */
        @Test
        void keywordSearchRejectsNonIdAndCaseInsensitiveSorts() {
            for (Sort sort :
                    List.of(
                            Sort.by("source"),
                            Sort.by("id", "source"),
                            Sort.by(Sort.Order.asc("id").ignoreCase()))) {
                assertThatThrownBy(() ->
                                orderSearchRepository.searchOrdersByKeyword(
                                        "Product", null, null, PageRequest.of(0, 10, sort)))
                        .hasMessageContaining("Keyword search only supports sorting by id");
            }
        }

        @ParameterizedTest
        @CsvSource({"0.3, 0.8, 3", "0.3, 1.0, 3", "0.9, 0.3, 3", "0.9, 0.8, 2"})
        @AllowNPlusOneSelects(comment = "Reads three page offsets per threshold pair")
        @AllowDuplicateSelects(comment = "Page totals may require repeating the count query")
        @ExpectMaxSelect(7) // Threshold setup, three page reads, and up to three counts
        void similarityMatchesEitherConditionInContentAndCount(
                double operatorThreshold, double threshold, int expectedCount) {
            // Keep the operator cutoff deterministic and scoped to this test's transaction.
            jdbcTemplate.queryForObject(
                    "SELECT set_config('pg_trgm.similarity_threshold', ?, true)",
                    String.class,
                    Double.toString(operatorThreshold));
            List<Order> orders =
                    orderRepository.saveAll(
                            List.of(
                                    TestData.getOrder().setSource("SomeWeb"),
                                    TestData.getOrder().setSource("SomeWeb"),
                                    TestData.getOrder().setSource("SomeWebSource")));

            // A full page forces the count query; exact matches may appear in either order.
            Page<Long> firstPage =
                    orderSearchRepository.searchOrdersBySimilarity(
                            "default", "SomeWeb", threshold, null, null, PageRequest.of(0, 2));
            assertThat(firstPage.getContent())
                    .containsExactlyInAnyOrder(orders.get(0).getId(), orders.get(1).getId());
            assertThat(firstPage.getTotalElements()).isEqualTo(expectedCount);

            // The partial match qualifies through either cutoff, but not when both exclude it.
            Page<Long> nextPage =
                    orderSearchRepository.searchOrdersBySimilarity(
                            "default", "SomeWeb", threshold, null, null, PageRequest.of(1, 2));
            List<Long> expectedRemainingIds =
                    expectedCount == 3 ? List.of(orders.get(2).getId()) : List.of();
            assertThat(nextPage.getContent()).containsExactlyElementsOf(expectedRemainingIds);
            assertThat(nextPage.getTotalElements()).isEqualTo(expectedCount);

            Page<Long> beyondLastPage =
                    orderSearchRepository.searchOrdersBySimilarity(
                            "default", "SomeWeb", threshold, null, null, PageRequest.of(2, 2));
            assertThat(beyondLastPage.getContent()).isEmpty();
            assertThat(beyondLastPage.getTotalElements()).isEqualTo(expectedCount);
        }

        /** Verifies trigram source matching and an empty result for an unrelated term. */
        @Test
        @AllowNPlusOneSelects(comment = "Independent searches for a match and a miss")
        @ExpectMaxSelect(2)
        void searchOrdersBySimilarity() {
            Order order1 = TestData.getOrder();
            order1.setSource("SomeWebSource");
            orderRepository.save(order1);

            Order order2 = TestData.getOrder();
            order2.setSource("OtherSource");
            orderRepository.save(order2);

            Page<Long> results =
                    orderSearchRepository.searchOrdersBySimilarity(
                            "default", "SomeWeb", 0.3, null, null, PageRequest.of(0, 10));
            assertThat(results.getContent()).containsExactly(order1.getId());

            results =
                    orderSearchRepository.searchOrdersBySimilarity(
                            "default", "NoMatchHere", 0.3, null, null, PageRequest.of(0, 10));
            assertThat(results.getContent()).isEmpty();
        }

        @Test
        void
                findByStatusAndLastModifiedDateLessThanOrderByIdAsc_RespectsRetryBoundaryAndStatusFilter() {
            Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
            Instant cutoff = now.minus(5, ChronoUnit.MINUTES);

            jdbcTemplate.batchUpdate(
                    """
                    INSERT INTO orders (id, customer_id, status, source, delivery_address_line1, delivery_address_city,
                                        delivery_address_state, delivery_address_zip_code, delivery_address_country,
                                        created_by, created_date, last_modified_date)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS timestamptz), CAST(? AS timestamptz))
                    """,
                    List.of(
                            // Same instant expressed with two SQL offsets; both rows qualify.
                            retryFixture(1001, "NEW", "2026-01-01 10:00:00+00"),
                            retryFixture(1002, "NEW", "2026-01-01 15:30:00+05:30"),
                            // Wrong status, null timestamp, and a timestamp after the cutoff.
                            retryFixture(1003, "CONFIRMED", "2026-01-01 10:00:00+00"),
                            retryFixture(1004, "NEW", null),
                            retryFixture(
                                    1005, "NEW", now.minus(1, ChronoUnit.MINUTES).toString())));

            // Also test JPA audited row persistence and epoch comparison
            Order auditedOrder = TestData.getOrder();
            auditedOrder.setStatus(OrderStatus.NEW);
            Order savedOrder = orderRepository.saveAndFlush(auditedOrder);
            assertThat(savedOrder.getCreatedDate()).isNotNull();

            // Read back via JDBC to compare epoch seconds
            long epochSecondsFromDb =
                    jdbcTemplate.queryForObject(
                            "SELECT EXTRACT(EPOCH FROM created_date)::bigint FROM orders WHERE id = ?",
                            Long.class,
                            savedOrder.getId());
            assertThat(epochSecondsFromDb)
                    .isCloseTo(savedOrder.getCreatedDate().getEpochSecond(), Offset.offset(1L));

            List<Order> result =
                    orderRepository.findByStatusAndLastModifiedDateLessThanOrderByIdAsc(
                            OrderStatus.NEW, cutoff);

            assertThat(result).extracting(Order::getId).containsExactly(1001L, 1002L);
        }

        private Object[] retryFixture(long id, String status, String lastModifiedDate) {
            return new Object[] {
                id,
                1L,
                status,
                "WEB",
                "Line1",
                "City",
                "State",
                "12345",
                "USA",
                "system",
                "2026-01-01 10:00:00+00",
                lastModifiedDate
            };
        }

        @Test
        @AllowNPlusOneSelects(comment = "Runs the same search under two tenant contexts")
        @AllowDuplicateSelects(
                comment = "Probes the same row count with and without a bound tenant")
        @AllowStatements(comment = "PostgreSQL SET LOCAL switches the tenant and database role")
        @AllowInlinedParameters(
                comment = "PostgreSQL SET LOCAL uses literal tenant and role values")
        // QuickPerf also counts the eleven SET LOCAL commands as selects.
        @ExpectMaxSelect(15) // Session commands, two tenant searches, and two direct RLS counts
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        void similaritySearchAndRlsIsolateTenantsUnderAppRuntime() {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Runnable cleanup =
                    () ->
                            tx.executeWithoutResult(status -> {
                                List<Object[]> args =
                                        List.<Object[]>of(new Object[] {"TenantSearchMatch"});
                                jdbcTemplate.batchUpdate(
                                        "DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE source = ?)",
                                        args);
                                jdbcTemplate.batchUpdate(
                                        "DELETE FROM orders WHERE source = ?", args);
                            });
            cleanup.run();
            try {
                TenantContext.runWithTenant(
                        "tenant-a",
                        () ->
                                tx.executeWithoutResult(status -> {
                                    Order orderA =
                                            TestData.getOrder().setSource("TenantSearchMatch");
                                    orderRepository.saveAndFlush(orderA);
                                }));
                TenantContext.runWithTenant(
                        "tenant-b",
                        () ->
                                tx.executeWithoutResult(status -> {
                                    Order orderB =
                                            TestData.getOrder().setSource("TenantSearchMatch");
                                    orderRepository.saveAndFlush(orderB);
                                }));

                TenantContext.runWithTenant(
                        "tenant-a",
                        () ->
                                tx.executeWithoutResult(status -> {
                                    Page<Long> pageA =
                                            orderSearchRepository.searchOrdersBySimilarity(
                                                    "tenant-a",
                                                    "TenantSearchMatch",
                                                    0.3,
                                                    null,
                                                    null,
                                                    PageRequest.of(0, 10));
                                    assertThat(pageA.getTotalElements()).isEqualTo(1L);
                                }));

                TenantContext.runWithTenant(
                        "tenant-b",
                        () ->
                                tx.executeWithoutResult(status -> {
                                    Page<Long> pageB =
                                            orderSearchRepository.searchOrdersBySimilarity(
                                                    "tenant-b",
                                                    "TenantSearchMatch",
                                                    0.3,
                                                    null,
                                                    null,
                                                    PageRequest.of(0, 10));
                                    assertThat(pageB.getTotalElements()).isEqualTo(1L);
                                }));

                tx.executeWithoutResult(status -> {
                    jdbcTemplate.execute("SET LOCAL ROLE app_runtime");
                    assertThat(
                                    jdbcTemplate.queryForObject(
                                            "SELECT count(*) FROM orders WHERE source = ?",
                                            Long.class,
                                            "TenantSearchMatch"))
                            .isZero();
                });

                tx.executeWithoutResult(status -> {
                    jdbcTemplate.execute("SET LOCAL ROLE app_runtime");
                    TenantContext.runWithTenant(
                            "tenant-a",
                            () ->
                                    assertThat(
                                                    jdbcTemplate.queryForObject(
                                                            "SELECT count(*) FROM orders WHERE source = ?",
                                                            Long.class,
                                                            "TenantSearchMatch"))
                                            .isEqualTo(1L));
                });
            } finally {
                cleanup.run();
            }
        }

        @Test
        void enforcesFailClosedAndTenantIsolationForRuntimeRole() {
            var tx = new TransactionTemplate(transactionManager);
            tx.executeWithoutResult(status -> {
                jdbcTemplate.execute("SET LOCAL ROLE app_runtime");
                assertThatThrownBy(() ->
                                jdbcTemplate.update(
                                        """
                                        INSERT INTO orders (id, customer_id, status, source, delivery_address_line1,
                                                            delivery_address_city, delivery_address_state,
                                                            delivery_address_zip_code, delivery_address_country,
                                                            created_by, tenant_id)
                                        VALUES (990001, 1, 'NEW', 'RlsFailClosed', '1 St', 'City', 'ST', '00000', 'US', 'test', 'tenant-a')
                                        """))
                        .hasMessageContaining("row-level security policy");
                status.setRollbackOnly();
            });
        }
    }
}

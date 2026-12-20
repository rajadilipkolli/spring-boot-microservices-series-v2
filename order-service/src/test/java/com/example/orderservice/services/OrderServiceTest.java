/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.common.dto.PagedResult;
import com.example.common.multitenancy.TenantProperties;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.exception.OrderNotFoundException;
import com.example.orderservice.mapper.OrderMapper;
import com.example.orderservice.model.request.OrderRequest;
import com.example.orderservice.model.response.OrderResponse;
import com.example.orderservice.repositories.OrderRepository;
import com.example.orderservice.repositories.OrderSearchRepository;
import com.example.orderservice.services.search.KeywordOrderSearchStrategy;
import com.example.orderservice.services.search.SimilarityOrderSearchStrategy;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OrderSearchRepository orderSearchRepository;
    @Mock private OrderMapper orderMapper;
    @Mock private PlatformTransactionManager transactionManager;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private MeterRegistry meterRegistry;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService =
                new OrderService(
                        orderRepository,
                        null,
                        orderMapper,
                        null,
                        null,
                        new TransactionTemplate(transactionManager),
                        meterRegistry,
                        List.of(
                                new KeywordOrderSearchStrategy(orderSearchRepository),
                                new SimilarityOrderSearchStrategy(
                                        orderSearchRepository, new TenantProperties())));
    }

    @Test
    void deleteRetriesCommitConflictAndKeepsFinalizedOrderStatus() {
        var firstTransaction = new SimpleTransactionStatus();
        var secondTransaction = new SimpleTransactionStatus();
        var initial = new Order().setId(10L);
        var finalized = new Order().setId(10L).setStatus(OrderStatus.CONFIRMED);
        when(transactionManager.getTransaction(any()))
                .thenReturn(firstTransaction, secondTransaction);
        doThrow(new OptimisticLockingFailureException("Concurrent status update"))
                .when(transactionManager)
                .commit(firstTransaction);
        when(orderRepository.findByIdAndDeletedFalse(10L))
                .thenReturn(Optional.of(initial), Optional.of(finalized));

        orderService.deleteOrderById(10L);

        var calls = inOrder(transactionManager, orderRepository);
        calls.verify(transactionManager).commit(firstTransaction);
        calls.verify(transactionManager).getTransaction(any());
        calls.verify(orderRepository).findByIdAndDeletedFalse(10L);
        calls.verify(orderRepository).save(finalized);
        calls.verify(transactionManager).commit(secondTransaction);
        assertThat(finalized.isDeleted()).isTrue();
        assertThat(finalized.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void updateRetriesWithReloadedOrder() {
        var firstTransaction = new SimpleTransactionStatus();
        var secondTransaction = new SimpleTransactionStatus();
        var initial = new Order().setId(10L);
        var finalized = new Order().setId(10L).setStatus(OrderStatus.CONFIRMED);
        var request = new OrderRequest(1L, List.of(), null);
        var response = OrderResponse.emptyResponse(10L);
        when(transactionManager.getTransaction(any()))
                .thenReturn(firstTransaction, secondTransaction);
        when(orderRepository.save(initial))
                .thenThrow(new OptimisticLockingFailureException("Concurrent status update"));
        when(orderRepository.findOrderById(10L)).thenReturn(Optional.of(finalized));
        when(orderRepository.save(finalized)).thenReturn(finalized);
        when(orderMapper.toResponse(finalized)).thenReturn(response);

        assertThat(orderService.updateOrder(request, initial)).isSameAs(response);

        var calls = inOrder(transactionManager, orderRepository, orderMapper);
        calls.verify(transactionManager).rollback(firstTransaction);
        calls.verify(transactionManager).getTransaction(any());
        calls.verify(orderRepository).findOrderById(10L);
        calls.verify(orderMapper).updateOrderFromOrderRequest(request, finalized);
        calls.verify(orderRepository).save(finalized);
        calls.verify(transactionManager).commit(secondTransaction);
    }

    @Test
    void updateDoesNotReviveAnOrderDeletedBeforeRetry() {
        var initial = new Order().setId(10L);
        when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus(), new SimpleTransactionStatus());
        when(orderRepository.save(initial))
                .thenThrow(new OptimisticLockingFailureException("Concurrent deletion"));
        when(orderRepository.findOrderById(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                        orderService.updateOrder(new OrderRequest(1L, List.of(), null), initial))
                .isInstanceOf(OrderNotFoundException.class);
        verify(orderRepository).save(any(Order.class));
    }

    @Test
    void findAllOrdersPreservesPaginationAndEverySortOrder() {
        PageRequest pageable =
                PageRequest.of(2, 5, Sort.by(Sort.Order.desc("createdDate"), Sort.Order.asc("id")));
        when(orderRepository.findAllOrders(pageable)).thenReturn(Page.empty(pageable));

        assertThat(orderService.findAllOrders(pageable).data()).isEmpty();

        verify(orderRepository).findAllOrders(pageable);
    }

    /**
     * Verifies that search responses preserve ID page order and metadata when orders load in a
     * different order.
     *
     * @param mode search strategy to exercise
     */
    @ParameterizedTest
    @ValueSource(strings = {"keyword", "similarity"})
    void searchPreservesIdPageOrderAndMetadata(String mode) {
        PageRequest pageable = PageRequest.of(1, 3);
        List<Long> ids = List.of(30L, 10L, 20L);
        Page<Long> page = new PageImpl<>(ids, pageable, 8);
        if ("similarity".equals(mode)) {
            when(orderSearchRepository.searchOrdersBySimilarity(
                            "default", "web", 0.3, null, null, pageable))
                    .thenReturn(page);
        } else {
            when(orderSearchRepository.searchOrdersByKeyword("web", null, null, pageable))
                    .thenReturn(page);
        }
        List<Order> loadedOrders =
                List.of(new Order().setId(10L), new Order().setId(20L), new Order().setId(30L));
        when(orderRepository.findByIdIn(ids)).thenReturn(loadedOrders);
        for (Order order : loadedOrders) {
            when(orderMapper.toResponse(order))
                    .thenReturn(OrderResponse.emptyResponse(order.getId()));
        }
        PagedResult<OrderResponse> result =
                orderService.searchOrders("web", mode, null, null, null, pageable);

        assertThat(result.data()).extracting(OrderResponse::orderId).containsExactly(30L, 10L, 20L);
        assertThat(result.totalElements()).isEqualTo(8);
        assertThat(result.pageNumber()).isEqualTo(2);
        assertThat(result.totalPages()).isEqualTo(3);
        assertThat(result.isFirst()).isFalse();
        assertThat(result.isLast()).isFalse();
        assertThat(result.hasNext()).isTrue();
        assertThat(result.hasPrevious()).isTrue();
    }
}

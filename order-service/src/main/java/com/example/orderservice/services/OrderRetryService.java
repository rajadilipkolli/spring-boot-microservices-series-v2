/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.orderservice.services;

import com.example.common.dto.OrderDto;
import com.example.common.logging.LogSanitizer;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import com.example.orderservice.entities.Order;
import com.example.orderservice.entities.OrderStatus;
import com.example.orderservice.mapper.OrderMapper;
import com.example.orderservice.model.OrderOutboxEvent;
import com.example.orderservice.repositories.OrderRepository;
import io.micrometer.observation.annotation.Observed;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Domain service responsible for reconciling and retrying orders stuck in NEW status. */
@Service
@Loggable
@Observed(name = "orderRetryService")
public class OrderRetryService {

    private static final Logger log = LoggerFactory.getLogger(OrderRetryService.class);

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final TenantProperties tenantProperties;
    private final TransactionTemplate transactionTemplate;

    public OrderRetryService(
            OrderRepository orderRepository,
            OrderMapper orderMapper,
            ApplicationEventPublisher eventPublisher) {
        this(orderRepository, orderMapper, eventPublisher, new TenantProperties(), null);
    }

    @Autowired
    public OrderRetryService(
            OrderRepository orderRepository,
            OrderMapper orderMapper,
            ApplicationEventPublisher eventPublisher,
            TenantProperties tenantProperties,
            PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.orderMapper = orderMapper;
        this.eventPublisher = eventPublisher;
        this.tenantProperties = tenantProperties;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.transactionTemplate = template;
        } else {
            this.transactionTemplate = null;
        }
    }

    /**
     * Republishes NEW orders last modified strictly more than five minutes ago, in ascending ID
     * order, binding each order's tenant context and generating a new attempt ID. Exceptions while
     * processing an individual order are caught so remaining orders are attempted; failures
     * fetching the orders propagate.
     */
    public void retryNewOrders() {
        Instant cutoff = Instant.now().minus(5, ChronoUnit.MINUTES);
        if (tenantProperties.isRlsEnabled()) {
            List<OrderRepository.RetryOrderRef> refs =
                    orderRepository.findRetryableNewOrderRefs(cutoff);
            for (OrderRepository.RetryOrderRef ref : refs) {
                try {
                    TenantContext.runWithTenant(
                            ref.getTenantId(), () -> executeRetryInTx(ref.getId()));
                } catch (Exception e) {
                    log.error("Failed to retry publishing order :{}", ref.getId(), e);
                }
            }
            return;
        }

        List<Order> byStatusOrderByIdAsc =
                orderRepository.findByStatusAndLastModifiedDateLessThanOrderByIdAsc(
                        OrderStatus.NEW, cutoff);
        byStatusOrderByIdAsc.forEach(order -> {
            try {
                TenantContext.runWithTenant(
                        order.getTenantId() != null ? order.getTenantId() : "default",
                        () -> retryOrderEntity(order));
            } catch (Exception e) {
                log.error("Failed to retry publishing order :{}", order.getId(), e);
            }
        });
    }

    private void executeRetryInTx(Long orderId) {
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> retryOrderById(orderId));
        } else {
            retryOrderById(orderId);
        }
    }

    private void retryOrderById(Long orderId) {
        orderRepository.findOrderById(orderId).ifPresent(this::retryOrderEntity);
    }

    private void retryOrderEntity(Order order) {
        OrderDto persistedOrderDto =
                this.orderMapper.toDto(order).withAttemptId(UUID.randomUUID().toString());
        log.info(
                "Retrying Order :{}",
                LogSanitizer.sanitizeForLog(String.valueOf(persistedOrderDto)));
        eventPublisher.publishEvent(OrderOutboxEvent.of(persistedOrderDto, order.getTenantId()));

        // Update lastModifiedDate to prevent immediate repolling and endless spam
        order.setLastModifiedDate(Instant.now());
        orderRepository.save(order);
    }
}

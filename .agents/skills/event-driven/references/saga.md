# Saga

A business process that spans several services or aggregates cannot be one transaction. Part of the `event-driven` skill; the events and the outbox that carry a saga are in `references/kafka.md`, a process that spans aggregates in Event Sourcing is in `references/event-sourcing.md`.

## Saga (Choreography)
**Problem:** Distributed transaction across multiple microservices

```java
// Shared event contract for the order and payment services.
public record OrderCreatedEvent(Long orderId, BigDecimal amount) {
}

// ✅ Choreography-based saga - each service listens and reacts
// The order service writes OrderCreatedEvent to the outbox in the order transaction.
@Service
public class OrderService {
    private final Outbox outbox;
    private final OrderRepository orderRepository;

    public OrderService(Outbox outbox, OrderRepository orderRepository) {
        this.outbox = outbox;
        this.orderRepository = orderRepository;
    }

    @Transactional
    public Order createOrder(OrderRequest request) {
        Order order = new Order();
        order.setStatus(OrderStatus.PENDING);
        order = orderRepository.save(order);
        outbox.append("order-events", order.getId(), new OrderCreatedEvent(order.getId(), request.amount()));
        return order;
    }

    @Transactional
    public void handlePaymentFailed(Long orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
    }
}

// Payment Service listens to OrderCreated, publishes PaymentCompleted or PaymentFailed
@Component
public class PaymentEventHandler {
    private final PaymentService paymentService;
    private final JsonMapper jsonMapper;

    public PaymentEventHandler(PaymentService paymentService, JsonMapper jsonMapper) {
        this.paymentService = paymentService;
        this.jsonMapper = jsonMapper;
    }

    // This example topic carries only OrderCreatedEvent. For more types, dispatch by header (kafka.md).
    @KafkaListener(topics = "order-events")
    public void on(ConsumerRecord<String, String> record) {
        Header type = record.headers().lastHeader("event-type");
        if (type == null || type.value() == null
                || !"OrderCreatedEvent".equals(new String(type.value(), StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Unsupported order event type");
        }
        OrderCreatedEvent event = jsonMapper.readValue(record.value(), OrderCreatedEvent.class);
        try {
            paymentService.charge(event.orderId(), event.amount());
            outboxRepository.save(OutboxEvent.of("PaymentCompleted", event.orderId()));
        } catch (PaymentException e) {
            // Publish PaymentFailed durably via the outbox → triggers compensating action
            outboxRepository.save(OutboxEvent.of("PaymentFailed", event.orderId(), e.getMessage()));
        }
    }
}
```

**Choreography vs Orchestration:**
| Aspect | Choreography | Orchestration |
|--------|-------------|---------------|
| Coupling | Low - services react to events | Higher - orchestrator knows all steps |
| Complexity | Hard to trace full flow | Centralized, easier to understand |
| Use when | Few steps, simple flows | Many steps, complex compensation |

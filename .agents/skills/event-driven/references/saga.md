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

// Shared outcome contracts.
public record PaymentCompleted(Long orderId) {
}

public record PaymentFailed(Long orderId, String reason) {
}

// Payment Service listens to OrderCreated, publishes PaymentCompleted or PaymentFailed
@Component
public class PaymentEventHandler {
    private final PaymentService paymentService;
    private final JsonMapper jsonMapper;
    private final PaymentOutcomeWriter outcomeWriter;

    public PaymentEventHandler(
            PaymentService paymentService, JsonMapper jsonMapper, PaymentOutcomeWriter outcomeWriter) {
        this.paymentService = paymentService;
        this.jsonMapper = jsonMapper;
        this.outcomeWriter = outcomeWriter;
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
        String idempotencyKey = "order-payment:" + event.orderId();
        try {
            paymentService.charge(event.orderId(), event.amount(), idempotencyKey);
        } catch (PaymentDeclinedException e) {
            // A confirmed decline triggers compensation; an uncertain outcome must be retried.
            outcomeWriter.record(event.orderId(), "FAILED",
                    new PaymentFailed(event.orderId(), "DECLINED"));
            return;
        }
        outcomeWriter.record(event.orderId(), "COMPLETED", new PaymentCompleted(event.orderId()));
    }
}

@Service
public class PaymentOutcomeWriter {
    private final JdbcClient jdbc;
    private final Outbox outbox;

    public PaymentOutcomeWriter(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Transactional
    public void record(Long orderId, String status, Object event) {
        int inserted = jdbc.sql("""
                INSERT INTO payment_outcome (order_id, status) VALUES (:orderId, :status)
                ON CONFLICT (order_id) DO NOTHING
                """)
                .param("orderId", orderId)
                .param("status", status)
                .update();
        if (inserted == 1) {
            outbox.append("payment-events", orderId, event);
        }
    }
}
```

The payment provider must persist and replay the result for the same idempotency key and amount
throughout the retry and replay window. Use an order ID unique in the provider account's namespace.
`charge` delegates to that provider and throws `PaymentDeclinedException` only for a confirmed,
final decline. Timeouts and unknown outcomes propagate to Kafka for retry with the same key.
The PostgreSQL `payment_outcome` table uses `order_id` as its primary key. The writer commits the
outcome and its outbox event together, using the same database and transaction manager. If either
write fails, both roll back; a retry can then record the provider's existing result.

**Choreography vs Orchestration:**
| Aspect | Choreography | Orchestration |
|--------|-------------|---------------|
| Coupling | Low - services react to events | Higher - orchestrator knows all steps |
| Complexity | Hard to trace full flow | Centralized, easier to understand |
| Use when | Few steps, simple flows | Many steps, complex compensation |

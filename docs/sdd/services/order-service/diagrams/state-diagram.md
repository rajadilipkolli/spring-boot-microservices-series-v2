# State Diagram: Order Lifecycle

```mermaid
stateDiagram-v2
    [*] --> NEW : Order created
    NEW --> CONFIRMED : payment=ACCEPT & stock=ACCEPT (confirm)
    NEW --> REJECTED : payment=REJECT & stock=REJECT (reject)
    NEW --> ROLLBACK : payment=REJECT XOR stock=REJECT (rollback)
    NEW --> FAILED : fail(source)
    CONFIRMED --> [*]
    REJECTED --> [*]
    ROLLBACK --> [*]
    FAILED --> [*]
```

Note: `OrderStatus` also defines `ACCEPT`, which is used for reservation outcomes on Kafka messages (`payment-orders`, `stock-orders`) and is not a valid target state for `Order#transitionTo`.

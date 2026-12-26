# State Diagram: API Gateway

Inventory circuit breaker and generation workflow lifecycle:

```mermaid
stateDiagram-v2
    [*] --> Closed
    Closed --> Open : failure threshold reached
    Open --> Fallback503 : route to /fallback/api/inventory
    Open --> HalfOpen : wait duration elapsed
    HalfOpen --> Closed : probe succeeds
    HalfOpen --> Open : probe fails
```

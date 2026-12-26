# Component Diagram: Payment Service

```mermaid
flowchart LR
    GW["api-gateway"] --> CustC["CustomerController"]
    GW --> DltC["DltAdminController"]
    CustC --> CustS["CustomerService"]
    CustC --> OrderP["OrderProxyService / OrderServiceProxy"]
    OrderP --> Ord["order-service"]
    CustS --> CustRepo["CustomerRepositoryImpl (jOOQ)"]
    Kafka["Kafka"] --> Listener["KafkaListenerConfig / PaymentOrderManageService"]
    Listener --> Engine["PaymentOperationEngine"]
    Engine --> Strat["Reserve / Capture / Release Strategies"]
    Engine --> Provider["TimeoutGuardedPaymentProvider / InternalLedgerAdapter"]
    Engine --> Outbox["OutboxEventRepositoryImpl"]
    Pub["OutboxPublisher (ShedLock)"] --> Outbox
    Pub --> Kafka
    Rec["PaymentReconciler (ShedLock)"] --> Engine
    DltC --> DltS["DltRecordService"]
    DltS --> Kafka
```

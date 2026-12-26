# Component Diagram: Order Service

```mermaid
flowchart TB
    subgraph Web["Web Layer"]
        Ctrl["OrderController (OrderApi)"]
        ExH["GlobalExceptionHandler"]
    end

    subgraph App["Services & Ports"]
        OrdSvc["OrderService"]
        GenSvc["OrderGeneratorService"]
        Idemp["OrderCreationIdempotency"]
        MngSvc["OrderManageService"]
        RetrySched["OrderRetryScheduler (JobRunr)"]
        RetrySvc["OrderRetryService"]
        CatPort["ProductVerificationPort / CatalogService"]
        CatProxy["CatalogServiceProxy"]
    end

    subgraph Search["Search Strategies"]
        SearchRepo["OrderSearchRepository"]
        KwStrat["KeywordOrderSearchStrategy"]
        SimStrat["SimilarityOrderSearchStrategy"]
    end

    subgraph Persistence["Persistence & Multi-Tenancy"]
        OrdRepo["OrderRepository / OrderItemRepository"]
        TenantCfg["TenantDataAutoConfiguration / TenantSqlSessionHelper"]
        PG["PostgreSQL (RLS + app_runtime + Outbox + JobRunr)"]
    end

    subgraph Messaging["Messaging & Streams"]
        Outbox["EventExternalizationConfig (Modulith Outbox)"]
        KStreams["KafkaStreamsConfig (order-saga-tenant-join)"]
        Kafka["Apache Kafka"]
    end

    Ctrl --> OrdSvc
    Ctrl --> GenSvc
    Ctrl -.-> ExH
    OrdSvc --> Idemp
    OrdSvc --> CatPort
    CatPort --> CatProxy
    OrdSvc --> KwStrat
    OrdSvc --> SimStrat
    KwStrat --> SearchRepo
    SimStrat --> SearchRepo
    OrdSvc --> OrdRepo
    OrdSvc --> Outbox
    RetrySched --> RetrySvc
    RetrySvc --> OrdRepo
    RetrySvc --> Outbox
    KStreams --> MngSvc
    MngSvc --> OrdRepo
    OrdRepo --> TenantCfg
    TenantCfg --> PG
    Idemp --> PG
    Outbox --> PG
    Outbox --> Kafka
    KStreams <--> Kafka
```

# State Diagram: Catalog Service

Product soft-delete lifecycle:

```mermaid
stateDiagram-v2
    [*] --> Active : POST create
    Active --> Active : PUT update
    Active --> Deleted : DELETE (soft-delete)
    Deleted --> Active : POST same product (restore)
```

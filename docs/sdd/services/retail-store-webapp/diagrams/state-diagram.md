# State Diagram: Retail Store Webapp

Session-backed shopping cart lifecycle (`CartState`):

```mermaid
stateDiagram-v2
    [*] --> Empty
    Empty --> Active : add item
    Active --> Active : update quantity / add item
    Active --> Empty : remove last item / clear
    Active --> CheckedOut : submit order
    CheckedOut --> Empty : reset cart
```

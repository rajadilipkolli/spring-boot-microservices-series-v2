# State Diagram: Retail Store Webapp

Session-backed shopping cart lifecycle (`CartState`):

```mermaid
stateDiagram-v2
    [*] --> Empty
    Empty --> Active : add item
    Active --> Active : update quantity / add item
    Active --> Empty : remove last item / clear
    Active --> Active : order submission fails (display error)
    Active --> CheckedOut : order created successfully
    CheckedOut --> Empty : reset cart
```

# State Diagram: Retail Store Webapp

Session-backed shopping cart lifecycle (`CartState`):

```mermaid
stateDiagram-v2
    [*] --> Empty
    Empty --> Active : add item
    Active --> Active : update quantity / add item
    Active --> Empty : remove last item / clear
    Active --> Active : order submission fails (display error)
    Active --> CheckedOut : order created (async cart deletion starts)
    CheckedOut --> Active : async cart deletion fails / revision conflict (cart retained, updatable)
    CheckedOut --> Empty : reset cart
```

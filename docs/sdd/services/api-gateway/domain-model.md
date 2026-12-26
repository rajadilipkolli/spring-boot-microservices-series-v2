# Domain Model: API Gateway

`api-gateway` has no persisted domain entities. Its models represent orchestration payloads and routing metadata:

| Type | Package | Role |
| :--- | :--- | :--- |
| `GenerationResponse` | `com.example.api.gateway.model` | Response payload for `POST /api/v1/generate` summarizing downstream step outcomes. |
| `ServiceResult` | `com.example.api.gateway.model` | Per-service execution outcome recorded by `GenerationOrchestrator`. |
| `ServiceType` | `com.example.api.gateway.model` | Enum identifying downstream services targeted during generation. |
| `GatewayProperties` | `com.example.api.gateway.config` | Bound configuration properties for gateway routing and timeouts. |
| `GatewayConstants` | `com.example.api.gateway.constants` | Shared header and path constants. |
| `ServiceCallException` | `com.example.api.gateway.exception` | Raised when a downstream generation HTTP call fails. |
| `WorkflowTimeoutException` | `com.example.api.gateway.exception` | Raised when a generation workflow exceeds its configured timeout. |

# Chaos test runner

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:51e12ed846c40e945cad60f7ebbaddd12cc4f21b5cacca8521a6f66bf86e142c -->

Run the script against a test cluster with Chaos Mesh installed and the retailstore CI deployment ready. The experiments select pods in the `retailstore` namespace. Set `APP_HEALTH_URL` to a gateway health endpoint reachable from the machine running the script.

For example, leave this port forward running in a separate terminal:

```bash
kubectl -n retailstore port-forward svc/api-gateway 8765:8765
```

From the repository root, run the gateway health checks:

```bash
APP_HEALTH_URL=http://127.0.0.1:8765/actuator/health bash deployment/k8s/chaos/run-chaos-tests.sh
```

To include authenticated order creation, set `ORDER_SMOKE_URL` to the full order endpoint (for example, `http://127.0.0.1:8765/order-service/api/orders`) and supply a valid bearer token in `ORDER_AUTH_TOKEN`. The optional `ORDER_SMOKE_BODY` overrides the seeded test order.

- **Pod outages:** All 100 gateway health probes must return HTTP 200. The CI deployment uses single replicas, so order availability is checked before injection and again after the affected workloads recover.
- **Network faults:** All 100 gateway health probes must return HTTP 200. If the order smoke check is enabled, at least 95 of 100 new orders must return HTTP 200 or 201.

Each HTTP probe has a five-second timeout. The runner removes the experiments on exit. Stop any manually started port forward when the run ends.


<!-- /coderabbit-ai-generated:v1 -->
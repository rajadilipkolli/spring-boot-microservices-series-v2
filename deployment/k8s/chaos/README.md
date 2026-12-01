<!-- coderabbit-ai-generated:v1 -->

# Chaos test runner

Run the script against a test cluster with Chaos Mesh installed and the target application deployed. Set `APP_HEALTH_URL` to the full health endpoint URL reachable from the machine running the script. Use the deployed application URL, or start a port forward in a separate terminal and keep it open for the run.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:47f6ff45d335234442e052b4389e1da08167feca555ef265e459f7165187aef7 -->

The bundled experiments select workloads in the `microservices` namespace. Make sure the namespace and pod labels in the experiment selectors match your test deployment. For example, to probe order-service deployed in that namespace:

```bash
kubectl -n microservices port-forward svc/order-service 18282:18282
```

From the repository root:

```bash
APP_HEALTH_URL=http://127.0.0.1:18282/actuator/health bash deployment/k8s/chaos/run-chaos-tests.sh
```

<!-- /coderabbit-ai-generated:v1 -->

Each probe has a five-second timeout. The run passes only if all 100 probes return HTTP 200. The runner removes the experiments on exit; stop any manually started port forward when the run ends.

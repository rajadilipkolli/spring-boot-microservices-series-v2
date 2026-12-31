# Kubernetes Observability Overlay

## Option 1: Baked-in OTel Java Agent (Default)
`kustomization.yaml` attaches `/workspace/BOOT-INF/classes/agent/opentelemetry-javaagent.jar` via `JAVA_TOOL_OPTIONS` with zero extra operator pods, keeping Kind / CircleCI free-tier resource usage minimal.

```bash
kubectl apply -k deployment/k8s/overlays/observability
```

## Option 2: OpenTelemetry Operator (Standard / Production)
For production clusters (EKS/GKE/AKS) or local experimentation with more headroom, the **OpenTelemetry Operator** is the standard approach—it decouples agent versions, sampling, and endpoints from individual Deployments.

### Run Locally
1. Install cert-manager (if not already installed) and the OpenTelemetry Operator:
   ```bash
   kubectl apply -f https://github.com/open-telemetry/opentelemetry-operator/releases/latest/download/opentelemetry-operator.yaml
   ```
2. Apply the `Instrumentation` resource:
   ```bash
   kubectl apply -f deployment/k8s/overlays/observability/otel-operator-instrumentation.yaml
   ```
3. Annotate any Deployment's pod template to enable automatic Java agent injection:
   ```yaml
   metadata:
     annotations:
       instrumentation.opentelemetry.io/inject-java: "retailstore/retailstore-java-instrumentation"
   ```
4. Remove the manual `-javaagent:...` flag from `JAVA_TOOL_OPTIONS` on any annotated Deployment so the agent isn't attached twice.

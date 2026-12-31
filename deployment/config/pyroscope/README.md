# Pyroscope Java Agent Setup

Grafana Pyroscope runs on `http://pyroscope:4040` (Docker Compose) and via `deployment/k8s/overlays/observability/pyroscope.yaml` (Kubernetes).

## Attach to a Service

The repository includes Pyroscope Java agent **2.10.0** at `deployment/config/pyroscope/pyroscope.jar`. Local Compose and CI use this same JAR. Update the JAR and the version here together when upgrading.

Mount the JAR and append it to the service’s existing `JAVA_TOOL_OPTIONS`. For example, for `order-service` in `deployment/docker-compose.yml`:
```yaml
volumes:
  - ./config/pyroscope/pyroscope.jar:/opt/pyroscope/pyroscope.jar:ro
environment:
  - PYROSCOPE_APPLICATION_NAME=order-service
  - PYROSCOPE_SERVER_ADDRESS=http://pyroscope:4040
  - PYROSCOPE_PROFILER_EVENT=itimer
  - PYROSCOPE_PROFILER_ALLOC=512k
  - PYROSCOPE_PROFILER_LOCK=10ms
  - JAVA_TOOL_OPTIONS=-javaagent:/workspace/BOOT-INF/classes/agent/opentelemetry-javaagent.jar -XX:MaxDirectMemorySize=64m -Xmx768m --enable-native-access=ALL-UNNAMED -javaagent:/opt/pyroscope/pyroscope.jar
```

Profiles will automatically appear under the **Pyroscope** datasource in Grafana and link from Tempo traces.

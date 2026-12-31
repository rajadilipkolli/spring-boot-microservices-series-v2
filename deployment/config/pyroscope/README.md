# Pyroscope Java Agent Setup

Grafana Pyroscope runs on `http://pyroscope:4040` (Docker Compose) and via `deployment/k8s/overlays/observability/pyroscope.yaml` (Kubernetes).

## Attach to a Service

1. Download the agent JAR once into `deployment/config/pyroscope/pyroscope.jar`:
   ```powershell
   Invoke-WebRequest `
     -Uri "https://github.com/grafana/pyroscope-java/releases/latest/download/pyroscope.jar" `
     -OutFile "deployment/config/pyroscope/pyroscope.jar"
   ```
2. Mount it into any service container and append it to `JAVA_TOOL_OPTIONS`:
   ```yaml
   volumes:
     - ./config/pyroscope/pyroscope.jar:/opt/pyroscope/pyroscope.jar:ro
   environment:
     - PYROSCOPE_APPLICATION_NAME=order-service
     - PYROSCOPE_SERVER_ADDRESS=http://pyroscope:4040
     - PYROSCOPE_PROFILER_EVENT=itimer
     - PYROSCOPE_PROFILER_ALLOC=512k
     - PYROSCOPE_PROFILER_LOCK=10ms
     - JAVA_TOOL_OPTIONS=-javaagent:/opt/pyroscope/pyroscope.jar -XX:MaxDirectMemorySize=64M -Xmx400m
   ```

Profiles will automatically appear under the **Pyroscope** datasource in Grafana and link from Tempo traces.

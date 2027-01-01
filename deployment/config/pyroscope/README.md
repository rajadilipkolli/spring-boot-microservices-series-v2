# Pyroscope Java Agent Setup

Grafana Pyroscope runs on `http://pyroscope:4040` (Docker Compose) and via `deployment/k8s/overlays/observability/pyroscope.yaml` (Kubernetes).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7e6c467a4be3e667d59be37886a5cd29997ce4ca2f05319b03fd0108a7895580 -->

## Download the Agent

The full-stack Compose services require the agent JAR, which is not included in the checkout. Run one of these commands from the repository root before starting the full stack.

Linux/macOS:

```bash
curl -fSL -o deployment/config/pyroscope/pyroscope.jar \
  https://github.com/grafana/pyroscope-java/releases/latest/download/pyroscope.jar
```

Windows PowerShell:

```powershell
Invoke-WebRequest `
  -Uri "https://github.com/grafana/pyroscope-java/releases/latest/download/pyroscope.jar" `
  -OutFile "deployment/config/pyroscope/pyroscope.jar"
```

## Attach to Another Service

To enable profiling for another service, mount the downloaded JAR and append the agent to its existing `JAVA_TOOL_OPTIONS`. For example, to profile `order-service` in the core stack (`deployment/docker-compose.yml`):

<!-- /coderabbit-ai-generated:v1 -->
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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8e3b8cdd588103d3af1d544a61d6f8373f2436b3d6996d42fbd9d38f30948c45 -->

## CircleCI Gatling Profiling

In `.circleci/continue_config.yml` (`gatling-tests` job):

- **Active profiles**: The Compose services use `itimer` for CPU profiling. CircleCI passes empty allocation and lock settings, so Compose uses its defaults of `512k` for allocation profiling and `10ms` for lock profiling.
- **2-minute plateau query window**: The `Print Pyroscope hot-path report` step queries `http://localhost:4040/querier.v1.QuerierService/ProfileTypes` and `SelectMergeStacktraces` over the last 2 minutes (`START_MS=$((END_MS - 120000))`) to isolate the steady-state Gatling plateau and exclude cold JVM startup C2 compilation.

<!-- /coderabbit-ai-generated:v1 -->

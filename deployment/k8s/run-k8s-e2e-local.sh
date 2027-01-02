#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# run-k8s-e2e-local.sh — Unified local & CI Kubernetes E2E runner
#   (used by both .github/workflows/k8s-e2e.yml [ci] and CircleCI [prod])
#
# Steps performed:
# 1. Validates Terraform Keycloak module format, init, and configuration
#    (scopes MSYS_NO_PATHCONV=1 for Windows Git Bash compatibility)
# 2. Creates (or reuses with --skip-cluster) the Kind cluster
# 3. Builds the local Keycloak Terraform runner image and loads all service
#    images into Kind (with ctr import fallback)
# 3b. For 'prod' overlay: bootstraps ephemeral test Vault via
#    bootstrap-test-vault.sh (KV v2 secrets + kubernetes-prod auth) and
#    provisions SAN-enabled retailstore-tls, retailstore-private-tls, and
#    jobrunr-auth secrets
# 4. Executes ./deployment/k8s/deploy.sh <overlay> (Envoy Gateway, CRDs,
#    Cert-Manager, CNPG, ESO, Strimzi Kafka, Vault sync, and rollouts)
# 4b. Validates the catalog PDB and completes a rollout before API traffic
# 5. Optional (--chaos): installs Chaos Mesh and runs chaos resilience tests
# 6. Runs E2E integration tests & consumer group checks against the Gateway
#    (uses HTTPS + truststore/--cacert for prod)
# 7. Validates NetworkPolicy and PodDisruptionBudget resources
# 8. Validates Kafka persistence (StatefulSet for ci, Strimzi pod for prod)
# 9. Validates NetworkPolicy isolation
# 12. For 'prod' overlay: validates Ingress Security (HTTPS redirect & public
#     JobRunr isolation returning 404 on public Gateway)
# 13. Optional (RUN_AUTOSCALING_TEST=true): installs KEDA, applies the
#     autoscaling overlay, and runs a bounded authenticated load test
# 14. Automatically collects diagnostics (resources, events, SecretStores,
#     ExternalSecrets, certificates, gateways, routes, and pod logs) into
#     k8s-diagnostics/ via EXIT trap on any non-zero exit before teardown
# ---------------------------------------------------------------------------
set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd -- "$SCRIPT_DIR/../.." && pwd)"
if command -v cygpath >/dev/null 2>&1; then
  PROJECT_ROOT="$(cygpath -m "$PROJECT_ROOT")"
fi
KIND_CONFIG="$PROJECT_ROOT/deployment/k8s/kind-config.yaml"

CLUSTER_NAME="kind"
NAMESPACE="retailstore"
DIAG_DIR="${DIAG_DIR:-$PROJECT_ROOT/k8s-diagnostics}"
LOAD_PID=

collect_diagnostics() {
  local exit_code=$1
  echo "=> Collecting Kubernetes diagnostics into ${DIAG_DIR} (exit code ${exit_code})..."
  mkdir -p "$DIAG_DIR/logs" || return
  kubectl get all,events,secretstores,externalsecrets,certificates,gateways,httproutes -n "$NAMESPACE" -o wide > "$DIAG_DIR/resources.txt" 2>&1 || true
  kubectl describe pods -n "$NAMESPACE" > "$DIAG_DIR/describe-pods.txt" 2>&1 || true
  kubectl get pods -A -o wide > "$DIAG_DIR/all-pods.txt" 2>&1 || true
  kubectl get events -A --field-selector type=Warning --sort-by=.lastTimestamp > "$DIAG_DIR/warnings.txt" 2>&1 || true
  for pod in $(kubectl get pods -n "$NAMESPACE" -o jsonpath='{.items[*].metadata.name}' 2>/dev/null); do
    kubectl logs -n "$NAMESPACE" "$pod" --all-containers --tail=-1 > "$DIAG_DIR/logs/${pod}.log" 2>&1 || true
    kubectl logs -n "$NAMESPACE" "$pod" --all-containers --previous --tail=-1 > "$DIAG_DIR/logs/${pod}.previous.log" 2>&1 || true
  done
  kafka_pod=$(kubectl get pods -n "$NAMESPACE" -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka -o jsonpath='{.items[0].metadata.name}' 2>/dev/null || true)
  if [[ -n "$kafka_pod" ]]; then
    MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" "pod/$kafka_pod" -- /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --all-groups --describe > "$DIAG_DIR/kafka-consumer-groups.txt" 2>&1 || true
  else
    MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" statefulset/kafka -- /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --all-groups --describe > "$DIAG_DIR/kafka-consumer-groups.txt" 2>&1 || true
  fi
  pg_pod=$(kubectl get pods -n "$NAMESPACE" -l cnpg.io/cluster=postgresql-ha -o jsonpath='{.items[0].metadata.name}' 2>/dev/null || true)
  if [[ -n "$pg_pod" ]]; then
    MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" "pod/$pg_pod" -- psql -U postgres -d appdb -c "SELECT 'public.outbox_events' AS tbl, status, count(*) FROM public.outbox_events GROUP BY status; SELECT 'payment.outbox_events' AS tbl, status, count(*) FROM payment.outbox_events GROUP BY status;" > "$DIAG_DIR/outbox-status.txt" 2>&1 || true
  else
    MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" statefulset/postgresql -- psql -U appuser -d appdb -c "SELECT 'public.outbox_events' AS tbl, status, count(*) FROM public.outbox_events GROUP BY status; SELECT 'payment.outbox_events' AS tbl, status, count(*) FROM payment.outbox_events GROUP BY status;" > "$DIAG_DIR/outbox-status.txt" 2>&1 || true
  fi
}

cleanup() {
  local exit_code=$?
  trap '' INT TERM
  if [[ -n "$LOAD_PID" ]]; then
    kill -TERM -- "-$LOAD_PID" 2>/dev/null || true
    wait "$LOAD_PID" 2>/dev/null || true
  fi
  collect_diagnostics "$exit_code" || true
  if declare -F cleanup_chaos >/dev/null; then
    cleanup_chaos
  fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

SKIP_CLUSTER="${SKIP_CLUSTER:-false}"
TEARDOWN="${TEARDOWN:-false}"
INSTALL_CHAOS="${INSTALL_CHAOS:-false}"
OVERLAY="${OVERLAY:-ci}"

while (($# > 0)); do
  case "$1" in
    --skip-cluster) SKIP_CLUSTER=true ;;
    --teardown) TEARDOWN=true ;;
    --chaos|chaos) INSTALL_CHAOS=true ;;
    dev|ci|staging|prod) OVERLAY="$1" ;;
    --overlay)
      shift
      OVERLAY="${1:-ci}"
      ;;
    --help)
      echo "Usage: ./run-k8s-e2e-local.sh [--skip-cluster] [--teardown] [--chaos|chaos] [dev|ci|staging|prod|--overlay <env>]"
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
  shift
done

echo "=========================================="
echo " Starting Local Kubernetes E2E Tests"
echo " (Mirroring .github/workflows/k8s-e2e.yml)"
echo "=========================================="

# ---------------------------------------------------------------------------
# 1. Terraform Validation Gate (Mirrors CI job: terraform-validate)
# ---------------------------------------------------------------------------
echo "=> Step 1: Validating Terraform Keycloak Module..."
if command -v terraform >/dev/null 2>&1; then
  (cd "$PROJECT_ROOT/deployment/terraform/keycloak" && \
    terraform fmt -check && \
    terraform init -backend=false -lockfile=readonly && \
    terraform validate)
else
  MSYS_NO_PATHCONV=1 docker run --rm -v "$PROJECT_ROOT/deployment/terraform/keycloak:/workspace" -w /workspace \
    hashicorp/terraform:1.17 fmt -check
  MSYS_NO_PATHCONV=1 docker run --rm -v "$PROJECT_ROOT/deployment/terraform/keycloak:/workspace" -w /workspace \
    hashicorp/terraform:1.17 init -backend=false -lockfile=readonly
  MSYS_NO_PATHCONV=1 docker run --rm -v "$PROJECT_ROOT/deployment/terraform/keycloak:/workspace" -w /workspace \
    hashicorp/terraform:1.17 validate
fi
echo "Terraform validation succeeded."

# ---------------------------------------------------------------------------
# 2. Kind Cluster Creation (Mirrors CI: Create k8s Kind Cluster)
# ---------------------------------------------------------------------------
if [[ "$SKIP_CLUSTER" != "true" ]]; then
  echo "=> Step 2: Creating Kind Cluster..."
  kind create cluster --name "$CLUSTER_NAME" --config "$KIND_CONFIG" || echo "Cluster may already exist."
else
  echo "=> Step 2: Reusing existing Kind Cluster."
fi

# ---------------------------------------------------------------------------
# 3. Image Preparation (Mirrors CI: Obtain and Load Images)
# Build the Terraform runner image locally so Kind tests against the current commit.
# Dedicated workflow (.github/workflows/terraform-runner-image.yml) publishes to DockerHub.
# ---------------------------------------------------------------------------
echo "=> Step 3: Building Terraform Runner & Loading Images into Kind..."
docker build -t dockertmt/mmv2-keycloak-terraform-runner:0.0.1-SNAPSHOT -f "$PROJECT_ROOT/deployment/terraform/Dockerfile" "$PROJECT_ROOT/deployment/terraform/"

images=(
  dockertmt/mmv2-config-server:0.0.1-SNAPSHOT
  dockertmt/mmv2-service-registry-25:0.0.1-SNAPSHOT
  dockertmt/mmv2-api-gateway:0.0.1-SNAPSHOT
  dockertmt/mmv2-catalog-service:0.0.1-SNAPSHOT
  dockertmt/mmv2-inventory-service:0.0.1-SNAPSHOT
  dockertmt/mmv2-order-service:0.0.1-SNAPSHOT
  dockertmt/mmv2-payment-service:0.0.1-SNAPSHOT
  dockertmt/mmv2-retail-store-webapp:0.0.1-SNAPSHOT
  dockertmt/mmv2-keycloak-terraform-runner:0.0.1-SNAPSHOT
)

for image in "${images[@]}"; do
  if [[ "$image" != "dockertmt/mmv2-keycloak-terraform-runner"* ]]; then
    docker pull "$image" || echo "Using local image for $image"
  fi
  if ! kind load docker-image "$image" --name "$CLUSTER_NAME"; then
    echo "Falling back to docker save | ctr import for $image..."
    docker save "$image" | docker exec -i "${CLUSTER_NAME}-control-plane" ctr --namespace=k8s.io images import -
  fi
done

# ---------------------------------------------------------------------------
# 3b. Provision required secrets for prod overlay
# deploy.sh enforces that retailstore-tls (kubernetes.io/tls) and
# jobrunr-auth (.htpasswd) exist before it proceeds with the prod overlay.
# In CI/kind we create a self-signed cert and a throwaway password.
# ---------------------------------------------------------------------------
E2E_TLS_DIR=""
if [[ "$OVERLAY" == "prod" ]]; then
  echo "=> Step 3b: Bootstrapping test Vault & provisioning required prod secrets..."
  bash "$SCRIPT_DIR/bootstrap-test-vault.sh" prod
  kubectl create namespace "$NAMESPACE" --dry-run=client -o yaml | kubectl apply -f -

  E2E_TLS_DIR=$(mktemp -d)
  MSYS2_ARG_CONV_EXCL="/CN=" openssl req -x509 -newkey rsa:2048 -days 365 -nodes \
    -keyout "$E2E_TLS_DIR/tls.key" -out "$E2E_TLS_DIR/tls.crt" \
    -subj "/CN=retailstore.local" \
    -addext "subjectAltName=DNS:retailstore.local,DNS:api.retailstore.local,DNS:keycloak.local,DNS:jobrunr.local"
  kubectl create secret tls retailstore-tls -n "$NAMESPACE" \
    --cert="$E2E_TLS_DIR/tls.crt" --key="$E2E_TLS_DIR/tls.key" \
    --dry-run=client -o yaml | kubectl apply -f -
  kubectl create secret tls retailstore-private-tls -n "$NAMESPACE" \
    --cert="$E2E_TLS_DIR/tls.crt" --key="$E2E_TLS_DIR/tls.key" \
    --dry-run=client -o yaml | kubectl apply -f -
  if command -v keytool >/dev/null 2>&1; then
    keytool -importcert -noprompt -alias retailstore-local \
      -file "$E2E_TLS_DIR/tls.crt" \
      -keystore "$E2E_TLS_DIR/truststore.p12" \
      -storetype PKCS12 -storepass changeit >/dev/null
  fi

  HTPASSWD_ENTRY="admin:$(openssl passwd -apr1 'admin')"
  kubectl create secret generic jobrunr-auth -n "$NAMESPACE" \
    --from-literal=".htpasswd=${HTPASSWD_ENTRY}" \
    --dry-run=client -o yaml | kubectl apply -f -

  # Pre-provision secrets that ExternalSecrets Operator would pull from Vault.
  # In CI the Vault service does not exist, so we seed placeholder values to
  # unblock pod scheduling.  ESO will report UpdateFailed but will NOT delete
  # these pre-provisioned secrets, so pods start normally.
  kubectl create secret generic postgres-credentials -n "$NAMESPACE" \
    --from-literal=POSTGRES_USER=appuser \
    --from-literal=POSTGRES_PASSWORD=demo-throwaway-pg-pass \
    --from-literal=username=appuser \
    --from-literal=password=demo-throwaway-pg-pass \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic config-server-credentials -n "$NAMESPACE" \
    --from-literal=CONFIG_SERVER_USR=dev-usr \
    --from-literal=CONFIG_SERVER_PWD=demo-throwaway-config-pass \
    --from-literal=SPRING_CLOUD_CONFIG_USERNAME=dev-usr \
    --from-literal=SPRING_CLOUD_CONFIG_PASSWORD=demo-throwaway-config-pass \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic app-runtime-credentials -n "$NAMESPACE" \
    --from-literal=APP_RUNTIME_PASSWORD=demo-throwaway-app-runtime-pass \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic webapp-oauth2-credentials -n "$NAMESPACE" \
    --from-literal=OAUTH2_CLIENT_SECRET="${TF_VAR_webapp_client_secret:-demo-throwaway-oauth-secret}" \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic keycloak-admin-credentials -n "$NAMESPACE" \
    --from-literal=KEYCLOAK_ADMIN=admin \
    --from-literal=KEYCLOAK_ADMIN_PASSWORD=demo-throwaway-kc-pass \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic keycloak-user-passwords -n "$NAMESPACE" \
    --from-literal=RAJA_PASSWORD=demo-throwaway-raja-pass \
    --from-literal=RETAIL_PASSWORD="${KEYCLOAK_RETAIL_PASSWORD:-demo-throwaway-retail-pass}" \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic redis-credentials -n "$NAMESPACE" \
    --from-literal=REDIS_PASSWORD=demo-throwaway-redis-pass \
    --dry-run=client -o yaml | kubectl apply -f -

  kubectl create secret generic s3-credentials -n "$NAMESPACE" \
    --from-literal=S3_ACCESS_KEY=demo-throwaway-s3-key \
    --from-literal=S3_SECRET_KEY=demo-throwaway-s3-secret \
    --dry-run=client -o yaml | kubectl apply -f -

  echo "prod secrets provisioned."
fi

# ---------------------------------------------------------------------------
# 4. Deploy Overlay (Mirrors CI: Deploy CI Overlay via deploy.sh)
# ---------------------------------------------------------------------------
echo "=> Step 4: Deploying '${OVERLAY}' Overlay via unified deploy.sh..."
(cd "$SCRIPT_DIR" && "${BASH:-bash}" ./deploy.sh "$OVERLAY")

# ---------------------------------------------------------------------------
# 4b. Validate Catalog PDB and Rollout
# ---------------------------------------------------------------------------
echo "=> Step 4b: Validating catalog PDB..."
kubectl get pdb -n "$NAMESPACE" catalog-service-pdb
max_unavailable=$(kubectl get pdb -n "$NAMESPACE" catalog-service-pdb -o jsonpath='{.spec.maxUnavailable}')
if [[ "$max_unavailable" != 1 ]]; then
  echo "PDB maxUnavailable check failed: expected 1, got ${max_unavailable:-<unset>}" >&2
  exit 1
fi

# Finish the catalog rollout before the API suite opens gateway connections.
# Rollout status can report success while the old pod is still terminating.
echo "=> Validating catalog deployment rollout..."
catalog_pods=$(kubectl get pods -n "$NAMESPACE" -l app=catalog-service -o name)
kubectl rollout restart deployment/catalog-service -n "$NAMESPACE"
kubectl rollout status deployment/catalog-service -n "$NAMESPACE" --timeout=120s
while IFS= read -r old_catalog_pod; do
  if [[ -n "$old_catalog_pod" ]]; then
    kubectl wait --for=delete "$old_catalog_pod" -n "$NAMESPACE" --timeout=120s
  fi
done <<< "$catalog_pods"

# Pod deletion does not invalidate Eureka's registry responses or the gateway's
# local discovery caches. Check the full registry view used by a new gateway.
catalog_ips=$(kubectl get pods -n "$NAMESPACE" -l app=catalog-service -o json |
  jq -ce '[.items[].status.podIP | strings] | unique | select(length > 0)')
registry_pods=$(kubectl get pods -n "$NAMESPACE" -l app=service-registry -o json |
  jq -er '.items | select(length > 0) | .[].metadata.name')
echo "=> Waiting for Eureka to advertise only the replacement catalog pods..."
registry_deadline=$((SECONDS + 120))
while IFS= read -r registry_pod; do
  registry_path="/api/v1/namespaces/$NAMESPACE/pods/$registry_pod:8761/proxy/eureka/apps"
  until MSYS_NO_PATHCONV=1 kubectl get --raw "$registry_path" --request-timeout=5s |
    jq -e --argjson expected "$catalog_ips" '
      [.applications.application[] | select(.name == "CATALOG-SERVICE") |
        .instance[] | select(.status == "UP") | .ipAddr] | unique == $expected
    ' >/dev/null; do
    if (( SECONDS >= registry_deadline )); then
      echo "Eureka pod $registry_pod did not converge to catalog pod IPs $catalog_ips" >&2
      exit 1
    fi
    sleep 2
  done
done <<< "$registry_pods"

echo "=> Restarting the API gateway to clear stale discovery data..."
gateway_pods=$(kubectl get pods -n "$NAMESPACE" -l app=api-gateway -o name)
kubectl rollout restart deployment/api-gateway -n "$NAMESPACE"
kubectl rollout status deployment/api-gateway -n "$NAMESPACE" --timeout=120s
while IFS= read -r old_gateway_pod; do
  if [[ -n "$old_gateway_pod" ]]; then
    kubectl wait --for=delete "$old_gateway_pod" -n "$NAMESPACE" --timeout=120s
  fi
done <<< "$gateway_pods"

# ---------------------------------------------------------------------------
# 5. Optional: Install Chaos Mesh controller & CRDs
# ---------------------------------------------------------------------------
if [[ "$INSTALL_CHAOS" == "true" ]]; then
  echo "=> Step 5: Installing Chaos Mesh controller & CRDs..."
  if ! command -v helm >/dev/null 2>&1; then
    echo "helm is required when using --chaos / chaos" >&2
    exit 1
  fi
  CHAOS_CONTEXT="kind-${CLUSTER_NAME}"
  PF_PID=
  stop_port_forward() {
    if [[ -n "$PF_PID" ]]; then
      kill "$PF_PID" 2>/dev/null || true
      wait "$PF_PID" 2>/dev/null || true
      PF_PID=
    fi
  }
  cleanup_chaos() {
    stop_port_forward
    echo "Cleaning up Chaos Mesh experiments on ${CHAOS_CONTEXT}..."
    kubectl --context "$CHAOS_CONTEXT" delete -k "$PROJECT_ROOT/deployment/k8s/chaos" --ignore-not-found=true || true
  }
  helm repo add chaos-mesh https://charts.chaos-mesh.org --force-update
  helm repo update chaos-mesh
  helm upgrade --install chaos-mesh chaos-mesh/chaos-mesh \
    --kube-context "$CHAOS_CONTEXT" \
    --namespace chaos-mesh \
    --create-namespace \
    --set chaosDaemon.runtime=containerd \
    --set chaosDaemon.socketPath=/run/containerd/containerd.sock \
    --wait
  kubectl --context "$CHAOS_CONTEXT" create namespace microservices-chaos --dry-run=client -o yaml | kubectl --context "$CHAOS_CONTEXT" apply -f -
  kubectl --context "$CHAOS_CONTEXT" port-forward -n "$NAMESPACE" svc/api-gateway 8765:8765 >/dev/null 2>&1 &
  PF_PID=$!
  sleep 5
  APP_HEALTH_URL="http://localhost:8765/actuator/health" \
    "${BASH:-bash}" "$PROJECT_ROOT/deployment/k8s/chaos/run-chaos-tests.sh"
  stop_port_forward
  echo "Chaos Mesh tests completed."
fi

# 6. Run E2E Validations (Mirrors CI: Run E2E Validations)
# ---------------------------------------------------------------------------
echo "=> Step 6: Running E2E Validations..."
# Add only missing names and ignore names mentioned in comments.
for gateway_host in retailstore.local keycloak.local api.retailstore.local jobrunr.local; do
  if awk -v host="$gateway_host" '
    { sub(/#.*/, ""); for (i = 2; i <= NF; i++) if (tolower($i) == host) found = 1 }
    END { exit !found }
  ' /etc/hosts; then
    continue
  fi
  if [[ -w /etc/hosts ]]; then
    printf '\n127.0.0.1 %s\n' "$gateway_host" >> /etc/hosts
  elif ! printf '\n127.0.0.1 %s\n' "$gateway_host" | sudo -n tee -a /etc/hosts >/dev/null; then
    echo "Add 127.0.0.1 $gateway_host to /etc/hosts before running the Kubernetes E2E tests." >&2
    exit 1
  fi
done

TF_VAR_webapp_client_secret="${TF_VAR_webapp_client_secret:-$(kubectl get secret webapp-oauth2-credentials -n "$NAMESPACE" -o jsonpath='{.data.OAUTH2_CLIENT_SECRET}' | base64 --decode)}"
KEYCLOAK_RETAIL_PASSWORD="${KEYCLOAK_RETAIL_PASSWORD:-$(kubectl get secret keycloak-user-passwords -n "$NAMESPACE" -o jsonpath='{.data.RETAIL_PASSWORD}' | base64 --decode)}"
export TF_VAR_webapp_client_secret KEYCLOAK_RETAIL_PASSWORD

E2E_SCHEME="http"
MVN_TLS_ARGS=()
CURL_TLS_ARGS=()
if [[ "$OVERLAY" == "prod" ]]; then
  E2E_SCHEME="https"
  if [[ -n "$E2E_TLS_DIR" && -f "$E2E_TLS_DIR/tls.crt" ]]; then
    CURL_TLS_ARGS=(--cacert "$E2E_TLS_DIR/tls.crt")
  fi
  if [[ -n "$E2E_TLS_DIR" && -f "$E2E_TLS_DIR/truststore.p12" ]]; then
    MVN_TLS_ARGS=(
      "-De2e.trustStore=${E2E_TLS_DIR}/truststore.p12"
      "-De2e.trustStoreType=PKCS12"
      "-De2e.trustStorePassword=changeit"
      "-DargLine=-Djavax.net.ssl.trustStore=${E2E_TLS_DIR}/truststore.p12 -Djavax.net.ssl.trustStorePassword=changeit"
    )
  fi
fi

set +e
"$PROJECT_ROOT/mvnw" -f "$PROJECT_ROOT/pom.xml" test -pl e2e-tests -DskipE2E=false \
  "-Dbase.url=${E2E_SCHEME}://api.retailstore.local" \
  "-Dkeycloak.url=${E2E_SCHEME}://keycloak.local" \
  "-Dwebapp.url=${E2E_SCHEME}://retailstore.local" \
  "-Djobrunr.url=${E2E_SCHEME}://jobrunr.local/dashboard" \
  "-Dkeycloak.client.secret=${TF_VAR_webapp_client_secret:-}" \
  "-Dkeycloak.password=${KEYCLOAK_RETAIL_PASSWORD:-}" \
  ${MVN_TLS_ARGS[@]+"${MVN_TLS_ARGS[@]}"}
mvn_exit=$?
set -e

if (( mvn_exit != 0 )); then
  echo "E2E Maven tests encountered failures." >&2
  if [[ -n "$E2E_TLS_DIR" ]]; then rm -rf "$E2E_TLS_DIR"; fi
  exit "$mvn_exit"
fi

# Request webapp via Gateway (fatal check: follows redirect, 200 expected)
echo "Verifying webapp reachable via Gateway..."
webapp_status=$(curl ${CURL_TLS_ARGS[@]+"${CURL_TLS_ARGS[@]}"} -s -L -o /dev/null -w "%{http_code}" "${E2E_SCHEME}://retailstore.local")
if [[ "$webapp_status" == "200" ]]; then
  echo "Webapp reachable via Gateway (HTTP status: $webapp_status)."
else
  echo "Fatal: Webapp smoke check via ${E2E_SCHEME}://retailstore.local returned unexpected status: $webapp_status" >&2
  if [[ -n "$E2E_TLS_DIR" ]]; then rm -rf "$E2E_TLS_DIR"; fi
  exit 1
fi

# OAuth2 Keycloak Test (best-effort smoke check)
if curl ${CURL_TLS_ARGS[@]+"${CURL_TLS_ARGS[@]}"} -s -f -X POST "${E2E_SCHEME}://keycloak.local/realms/retailstore/protocol/openid-connect/token" \
  --data-urlencode "client_id=retailstore-webapp" \
  --data-urlencode "client_secret=${TF_VAR_webapp_client_secret}" \
  --data-urlencode "grant_type=password" \
  --data-urlencode "username=retail" \
  --data-urlencode "password=${KEYCLOAK_RETAIL_PASSWORD}" | grep -q access_token; then
  echo "Keycloak token endpoint returned access_token."
else
  echo "Warning: Keycloak smoke check failed to obtain access_token."
fi

if [[ -n "$E2E_TLS_DIR" ]]; then
  rm -rf "$E2E_TLS_DIR"
fi

# ---------------------------------------------------------------------------
# 8b. Validate Kafka Consumer Groups Protocol
# ---------------------------------------------------------------------------
echo "=> Step 6b: Validating Kafka Consumer Groups Protocol..."
if kubectl get statefulset/kafka -n "$NAMESPACE" >/dev/null 2>&1; then
  groups_output=$(MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" statefulset/kafka -- /bin/bash -c "/opt/kafka/bin/kafka-groups.sh --bootstrap-server localhost:9092 --list")
else
  kafka_pod=$(kubectl get pod -n "$NAMESPACE" -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka -o jsonpath='{.items[0].metadata.name}')
  groups_output=$(MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" "pod/$kafka_pod" -- /bin/bash -c "/opt/kafka/bin/kafka-groups.sh --bootstrap-server localhost:9092 --list")
fi
echo "Current Kafka groups:"
echo "$groups_output"

for group in payment stock product; do
  if ! echo "$groups_output" | grep -E "^${group}[[:space:]]+.*[[:space:]]+consumer([[:space:]]|$)"; then
    echo "Error: Group '$group' is not using protocol 'consumer'." >&2
    echo "$groups_output" >&2
    exit 1
  fi
  echo "Group '$group' verified with protocol 'consumer'."
done

if ! echo "$groups_output" | grep -iE "^order-service[[:space:]]+.*[[:space:]]+classic([[:space:]]|$)"; then
  echo "Error: 'order-service' is not using classic protocol." >&2
  echo "$groups_output" >&2
  exit 1
fi
echo "Group 'order-service' verified with classic Streams protocol."

# ---------------------------------------------------------------------------
# 7. Validate NetworkPolicy and PDBs (Mirrors CI: Validate NetworkPolicy and PDBs)
# ---------------------------------------------------------------------------
echo "=> Step 7: Validating NetworkPolicy and PDBs..."
kubectl get pdb -n "$NAMESPACE" api-gateway-pdb
kubectl get pdb -n "$NAMESPACE" retail-store-webapp-pdb
kubectl get networkpolicy -n "$NAMESPACE" default-deny-all
kubectl get networkpolicy -n "$NAMESPACE" explicit-egress-for-apps

# ---------------------------------------------------------------------------
# 8. Validate Kafka Persistence (Mirrors CI: Validate Kafka Persistence)
# ---------------------------------------------------------------------------
echo "=> Step 8: Validating Kafka Persistence..."
if kubectl get statefulset/kafka -n "$NAMESPACE" >/dev/null 2>&1; then
  MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" statefulset/kafka -- /bin/bash -c "echo 'hello-kafka' | /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic persistence-test"

  echo "Deleting Kafka Pod to test persistence..."
  kubectl delete pod kafka-0 -n "$NAMESPACE"

  kubectl rollout status statefulset/kafka -n "$NAMESPACE" --timeout=300s
  kubectl wait --namespace "$NAMESPACE" --for=condition=ready pod/kafka-0 --timeout=300s

  echo "Verifying Kafka data survived..."
  result=$(MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" statefulset/kafka -- /bin/bash -c "/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic persistence-test --from-beginning --max-messages 1 --timeout-ms 10000")
else
  kafka_pod=$(kubectl get pod -n "$NAMESPACE" -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka -o jsonpath='{.items[0].metadata.name}')
  MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" "pod/$kafka_pod" -- /bin/bash -c "echo 'hello-kafka' | /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic persistence-test"

  echo "Deleting Strimzi Kafka Pod ($kafka_pod) to test persistence..."
  kubectl delete pod "$kafka_pod" -n "$NAMESPACE"

  until kubectl get pod -n "$NAMESPACE" -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka --no-headers 2>/dev/null | awk 'NF { found=1 } END { exit(found ? 0 : 1) }'; do
    sleep 2
  done
  kubectl wait --namespace "$NAMESPACE" --for=condition=ready pod -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka --timeout=300s
  kafka_pod=$(kubectl get pod -n "$NAMESPACE" -l strimzi.io/cluster=kafka,strimzi.io/kind=Kafka -o jsonpath='{.items[0].metadata.name}')

  echo "Verifying Kafka data survived..."
  result=$(MSYS_NO_PATHCONV=1 kubectl exec -n "$NAMESPACE" "pod/$kafka_pod" -- /bin/bash -c "/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic persistence-test --from-beginning --max-messages 1 --timeout-ms 10000")
fi
if [[ "$result" != *"hello-kafka"* ]]; then
  echo "Kafka persistence test failed. Did not find message." >&2
  exit 1
fi
echo "Kafka persistence test passed."

echo "Allowing application consumers to reconnect and rebalance after Kafka restart..."
sleep 10

# ---------------------------------------------------------------------------
# ---------------------------------------------------------------------------
# 9. Validate Network Policies (Mirrors CI: Validate Network Policies)
# ---------------------------------------------------------------------------
echo "=> Step 9: Validating Network Policies..."
run_probe() {
  local pod_name="$1"
  local app_label="$2"
  local target_host="$3"
  local target_port="$4"
  local timeout_flag="${5:-}"

  # Clean up any leftover probe pod before starting
  kubectl delete pod "$pod_name" -n "$NAMESPACE" --ignore-not-found --wait=true >/dev/null 2>&1 || true

  # Ensure the probe pod is deleted upon function exit
  trap 'kubectl delete pod "$pod_name" -n "$NAMESPACE" --ignore-not-found --wait=true >/dev/null 2>&1 || true' RETURN

  echo "Creating probe pod $pod_name..."
  if ! kubectl run "$pod_name" \
    --image=busybox:1.36 \
    --labels="app=$app_label" \
    -n "$NAMESPACE" \
    --restart=Never \
    --attach=false \
    --command -- sh -c "nc $timeout_flag -z $target_host $target_port; echo \"NC_STATUS:\$?\""; then
    echo "Error: Failed to create probe pod $pod_name" >&2
    return 2
  fi

  echo "Waiting for probe pod $pod_name to complete..."
  if ! kubectl wait --for=jsonpath='{.status.phase}'=Succeeded pod/"$pod_name" -n "$NAMESPACE" --timeout=60s; then
    echo "Error: Probe pod $pod_name failed to complete or timed out" >&2
    kubectl describe pod "$pod_name" -n "$NAMESPACE" >&2 || true
    return 2
  fi

  local pod_logs
  pod_logs=$(kubectl logs "$pod_name" -n "$NAMESPACE" 2>&1) || {
    echo "Error: Failed to retrieve logs for probe pod $pod_name" >&2
    return 2
  }

  local nc_status
  nc_status=$(echo "$pod_logs" | sed -n 's/^NC_STATUS://p' | tr -d '\r')
  if [[ -z "$nc_status" ]]; then
    echo "Error: Could not parse NC_STATUS from probe pod $pod_name logs:" >&2
    echo "$pod_logs" >&2
    return 2
  fi

  return "$nc_status"
}

set +e
run_probe test-api-gateway api-gateway catalog-service 18080
status_allowed=$?
set -e

if [ "$status_allowed" -eq 2 ]; then
  echo "Allowed path probe test execution failed (pod lifecycle/wait/log error)" >&2
  exit 1
elif [ "$status_allowed" -ne 0 ]; then
  echo "Allowed path failed (nc status: $status_allowed)" >&2
  exit 1
fi
echo "Allowed path succeeded."

set +e
run_probe test-catalog-service catalog-service api-gateway 8765 "-w 3"
status_disallowed=$?
set -e

if [ "$status_disallowed" -eq 2 ]; then
  echo "Disallowed path probe test execution failed (pod lifecycle/wait/log error)" >&2
  exit 1
elif [ "$status_disallowed" -eq 0 ]; then
  echo "Disallowed path succeeded!" >&2
  exit 1
else
  echo "Disallowed path blocked (nc status: $status_disallowed)."
fi

# ---------------------------------------------------------------------------
# 12. Validate Ingress Security (prod overlay only)
# ---------------------------------------------------------------------------
if [[ "$OVERLAY" == "prod" ]]; then
  echo "=> Step 12: Validating Ingress Security (HTTPS redirect & public JobRunr isolation)..."
  redirect_code=$(curl -s -o /dev/null -w "%{http_code}" -H "Host: retailstore.local" http://localhost || echo "000")
  if [[ "$redirect_code" != "308" && "$redirect_code" != "301" ]]; then
    echo "ERROR: Expected 301/308 redirect for http://retailstore.local, got ${redirect_code}" >&2
    exit 1
  fi
  jobrunr_code=$(curl -sk -o /dev/null -w "%{http_code}" -H "Host: jobrunr.local" https://localhost || echo "000")
  if [[ "$jobrunr_code" != "404" ]]; then
    echo "ERROR: Expected 404 (not exposed on public Gateway) for https://jobrunr.local, got ${jobrunr_code}" >&2
    exit 1
  fi
  echo "Ingress security validation passed (redirect=${redirect_code}, public jobrunr=${jobrunr_code})."
fi

# ---------------------------------------------------------------------------
# 13. Optional: KEDA / HPA Autoscaling Load Test (opt-in via RUN_AUTOSCALING_TEST=true)
# ---------------------------------------------------------------------------
if [[ "${RUN_AUTOSCALING_TEST:-false}" == "true" ]]; then
  echo "=> Step 13: Running KEDA/HPA Autoscaling Load Test..."
  KEDA_VERSION="${KEDA_VERSION:-v2.16.1}"
  kubectl apply --server-side -f "https://github.com/kedacore/keda/releases/download/${KEDA_VERSION}/keda-${KEDA_VERSION#v}.yaml"
  kubectl wait --for=condition=ready pod -l app=keda-operator -n keda --timeout=120s

  kubectl apply -k "$PROJECT_ROOT/deployment/k8s/overlays/autoscaling/"
  for svc in api-gateway catalog-service inventory-service order-service payment-service; do
    kubectl rollout status "deployment/${svc}" -n "$NAMESPACE" --timeout=180s
  done

  # Wait for KEDA to finish registering ScaledObjects before sending load.
  kubectl wait --for=condition=Ready ScaledObject inventory-service-scaler -n "$NAMESPACE" --timeout=120s 2>/dev/null || true
  # Prod overlay caps gateway at 20 req/s; raise limit so load traffic reaches Kafka.
  kubectl patch BackendTrafficPolicy base-traffic-policy -n "$NAMESPACE" --type='json' \
    -p='[{"op":"replace","path":"/spec/rateLimit/local/rules/0/limit/requests","value":500}]' \
    2>/dev/null || true

  if [[ "$OVERLAY" == "prod" ]]; then
    API_BASE="https://api.retailstore.local"
    TOKEN_URL="https://keycloak.local/realms/retailstore/protocol/openid-connect/token"
    CURL_TLS_FLAGS=(-k)
  else
    API_BASE="http://api.retailstore.local"
    TOKEN_URL="http://keycloak.local/realms/retailstore/protocol/openid-connect/token"
    CURL_TLS_FLAGS=()
  fi

  OAUTH2_CLIENT_SECRET="${OAUTH2_CLIENT_SECRET:-$TF_VAR_webapp_client_secret}"
  E2E_ADMIN_USER="${E2E_ADMIN_USER:-retail}"
  E2E_ADMIN_PASS="${E2E_ADMIN_PASS:-$KEYCLOAK_RETAIL_PASSWORD}"
  AUTH_TOKEN=$(curl -fsS "${CURL_TLS_FLAGS[@]}" -X POST "$TOKEN_URL" \
    --data-urlencode "grant_type=password" \
    --data-urlencode "client_id=retailstore-webapp" \
    --data-urlencode "client_secret=${OAUTH2_CLIENT_SECRET}" \
    --data-urlencode "username=${E2E_ADMIN_USER}" \
    --data-urlencode "password=${E2E_ADMIN_PASS}" \
    --data-urlencode "scope=openid email" | jq -er '.access_token | select(length > 0)')

  LOAD_REQUESTS="${LOAD_REQUESTS:-500}"
  LOAD_CONCURRENCY="${LOAD_CONCURRENCY:-25}"
  LOAD_RUN_ID="$(date +%s)-$$"
  PRODUCT_CODE="LOAD-${LOAD_RUN_ID}"
  load_curl=(curl -fsS --max-time 30 "${CURL_TLS_FLAGS[@]}" -H "Authorization: Bearer ${AUTH_TOKEN}" -H "Content-Type: application/json")

  catalog_ready=false
  for ((attempt=0; attempt<12; attempt++)); do
    if "${load_curl[@]}" -o /dev/null -X POST "${API_BASE}/catalog-service/api/catalog" \
      -d "{\"productCode\":\"${PRODUCT_CODE}\",\"productName\":\"Autoscaling test product\",\"price\":0.10}"; then
      catalog_ready=true
      break
    fi
    sleep 5
  done
  if [[ "$catalog_ready" != "true" ]]; then
    echo "ERROR: Failed to create catalog product ${PRODUCT_CODE} via ${API_BASE} after retries." >&2
    exit 1
  fi
  inventory_ready=false
  for ((attempt=0; attempt<30; attempt++)); do
    if "${load_curl[@]}" -o /dev/null "${API_BASE}/inventory-service/api/inventory/${PRODUCT_CODE}" 2>/dev/null; then
      inventory_ready=true
      break
    fi
    sleep 2
  done
  if [[ "$inventory_ready" != "true" ]]; then
    echo "ERROR: Inventory was not provisioned for ${PRODUCT_CODE}." >&2
    exit 1
  fi
  "${load_curl[@]}" --retry 5 --retry-delay 2 -o /dev/null -X PUT "${API_BASE}/inventory-service/api/inventory/product/${PRODUCT_CODE}" \
    -d "{\"productCode\":\"${PRODUCT_CODE}\",\"availableQuantity\":${LOAD_REQUESTS}}"

  # Warm up catalog-service /exists before the concurrent burst so the circuit breaker does not trip on cold connect.
  "${load_curl[@]}" --retry 10 --retry-delay 2 -o /dev/null "${API_BASE}/catalog-service/api/catalog/exists?productCode=${PRODUCT_CODE}"

  CUSTOMER_ID=$("${load_curl[@]}" -X POST "${API_BASE}/payment-service/api/customers" \
    -d "{\"name\":\"Load Test\",\"email\":\"load-${LOAD_RUN_ID}@example.com\",\"phone\":\"1234567890\",\"addressLine1\":\"1 Test St\",\"city\":\"Test City\",\"state\":\"CA\",\"zipCode\":\"94105\",\"country\":\"USA\",\"amountAvailable\":1000000}" \
    | jq -er '.customerId')
  if [[ ! "$CUSTOMER_ID" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: Customer creation did not return a numeric ID." >&2
    exit 1
  fi

  # Ensure orders and inventory-availability topics have multiple partitions for multi-instance scaling.
  kafka_target=$(kubectl get pods -n "$NAMESPACE" -l strimzi.io/name=kafka-kafka -o jsonpath='{.items[0].metadata.name}' 2>/dev/null || true)
  if [[ -n "$kafka_target" ]]; then
    kafka_target="pod/${kafka_target}"
  else
    kafka_target="statefulset/kafka"
  fi
  kubectl exec -n "$NAMESPACE" "$kafka_target" -- \
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --alter --topic orders --partitions 3
  kubectl exec -n "$NAMESPACE" "$kafka_target" -- \
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --alter --topic inventory-availability --partitions 3

  echo "Sending ${LOAD_REQUESTS} authenticated order requests (concurrency=${LOAD_CONCURRENCY})..."
  # Defer cancellation until the load process group is registered for cleanup.
  load_start_status=0
  trap 'load_start_status=130' INT
  trap 'load_start_status=143' TERM
  set -m
  (
    seq 1 "$LOAD_REQUESTS" | xargs -P "$LOAD_CONCURRENCY" -I{} \
      "${load_curl[@]}" --retry 5 --retry-delay 1 -H "Idempotency-Key: load-${LOAD_RUN_ID}-{}" -o /dev/null -X POST "${API_BASE}/order-service/api/orders" \
      -d "{\"customerId\":${CUSTOMER_ID},\"items\":[{\"productCode\":\"${PRODUCT_CODE}\",\"quantity\":1,\"productPrice\":0.10}],\"deliveryAddress\":{\"addressLine1\":\"1 Test St\",\"city\":\"Test City\",\"state\":\"CA\",\"zipCode\":\"94105\",\"country\":\"USA\"}}"
  ) &
  LOAD_PID=$!
  set +m
  trap 'exit 130' INT
  trap 'exit 143' TERM
  if (( load_start_status != 0 )); then
    exit "$load_start_status"
  fi

  echo "Waiting for autoscaler to trigger..."
  max_replicas=1
  while kill -0 "$LOAD_PID" 2>/dev/null; do
    replicas=$(kubectl get deployment inventory-service -n "$NAMESPACE" -o jsonpath="{.spec.replicas}" 2>/dev/null || echo "1")
    if (( replicas > max_replicas )); then
      max_replicas=$replicas
      echo "inventory-service scaled to ${max_replicas} replicas during load!"
    fi
    sleep 3
  done
  load_status=0
  wait "$LOAD_PID" || load_status=$?
  LOAD_PID=
  if (( load_status != 0 )); then
    exit "$load_status"
  fi

  for ((attempt=0; attempt<=12; attempt++)); do
    if (( max_replicas > 1 )); then
      break
    fi
    if (( attempt > 0 )); then
      sleep 5
    fi
    replicas=$(kubectl get deployment inventory-service -n "$NAMESPACE" -o jsonpath="{.spec.replicas}")
    if (( replicas > max_replicas )); then
      max_replicas=$replicas
      break
    fi
  done
  echo "inventory-service max replicas: ${max_replicas}"
  if (( max_replicas <= 1 )); then
    echo "ERROR: Autoscaling did not scale inventory-service above 1 replica." >&2
    exit 1
  fi

  echo "=> Waiting for inventory-service to scale back down to 1 replica..."
  scaled_down=false
  for ((attempt=0; attempt<18; attempt++)); do
    replicas=$(kubectl get deployment inventory-service -n "$NAMESPACE" -o jsonpath="{.spec.replicas}" 2>/dev/null || echo "0")
    if (( replicas == 1 )); then
      scaled_down=true
      echo "inventory-service scaled back down to 1 replica."
      break
    fi
    sleep 5
  done
  if [[ "$scaled_down" != "true" ]]; then
    echo "WARN: inventory-service did not scale back down to 1 replica within 90s (current: ${replicas})." >&2
  fi
  echo "Autoscaling triggered successfully!"
fi

echo "=========================================="
echo " All Local Kubernetes E2E Tests Succeeded!"
echo "=========================================="

# ---------------------------------------------------------------------------
# Teardown (if requested)
# ---------------------------------------------------------------------------
if [[ "$TEARDOWN" == "true" ]]; then
  echo "=> Tearing down Kind cluster as requested..."
  kind delete cluster --name "$CLUSTER_NAME"
fi

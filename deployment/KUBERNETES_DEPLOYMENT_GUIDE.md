# Kubernetes Deployment Guide

This guide describes how to deploy the Spring Boot microservices on Kubernetes using Kind, Minikube, or another Kubernetes cluster.

---

## 🗺️ Understanding Kubernetes – A Simple Overview

> **No prior Kubernetes knowledge required.** This section explains what Kubernetes is and how it works in plain language, using everyday analogies.

### 🏢 What is Kubernetes?

Think of Kubernetes like the **manager of a large office building**.

- Your **applications** (microservices) are the **employees** doing actual work.
- **Kubernetes** is the building manager who decides:
  - Which floor (server) each employee sits on.
  - What happens when an employee calls in sick (crashes) — hire a replacement immediately.
  - How many employees are needed when it gets busy (auto-scaling).
  - Who is allowed through the front door (security / ingress).

Without Kubernetes you would have to manually restart crashed apps, manually move apps between servers, and manually decide how many copies to run. Kubernetes does all of this **automatically**.

---

### 🧱 Key Building Blocks

| Concept                | Plain English Analogy            | What it does in this project                                                             |
|------------------------|----------------------------------|------------------------------------------------------------------------------------------|
| **Cluster**            | The whole office building        | A group of computers that run your apps together                                         |
| **Node**               | A single floor of the building   | One physical or virtual machine in the cluster                                           |
| **Pod**                | One desk on a floor              | The smallest unit — holds one running app container                                      |
| **Deployment**         | HR policy for a team             | Declares how many copies of an app should run and keeps them healthy                     |
| **StatefulSet**        | A department with assigned desks | Like a Deployment, but for apps that need a stable identity (e.g. Kafka, databases)      |
| **Service**            | The internal phone directory     | Gives each app a stable address so other apps can find it                                |
| **Gateway API**        | The front-door receptionist      | Routes outside traffic (web browser requests) to the right internal app via Gateway & HTTPRoute |
| **Namespace**          | A separate wing of the building  | Logical boundary to group related resources — all retailstore apps live in `retailstore` |
| **ConfigMap / Secret** | Employee handbook / safe         | ConfigMap stores non-sensitive configuration values; Secret stores sensitive values such as passwords and API keys |

---

### 🏗️ How the Retail Store Fits Together

Here is how client traffic travels through the system:

```
Client (Browser / curl / test runner)
     │
     ▼
┌─────────────────────────────────────────────────────────────┐
│             Envoy Gateway (NodePort :80 / :443)             │
│                    retailstore-gateway                      │
└──────┬──────────────────┬───────────────────┬───────────────┘
       │                  │                   │               │
       │ host:            │ host:             │ host:         │ host:
       │ retailstore.     │ keycloak.         │ jobrunr.      │ api.retailstore.
       │ local            │ local             │ local         │ local
       ▼                  ▼                   ▼               ▼
┌──────────────┐   ┌──────────────┐   ┌──────────────┐   ┌──────────────────────────┐
│ retail-store-│   │   Keycloak   │   │ order-service│   │       API Gateway        │
│ webapp       │   │   (:8080)    │   │ (:28282      │   │       (:8765)            │
│ (:8080)      │   │              │   │  dashboard)  │   │  Spring Cloud Gateway    │
└──────────────┘   └──────────────┘   └──────────────┘   └──┬──────┬──────┬──────┬──┘
                                                            │      │      │      │
                                    /catalog-service ───────┘      │      │      └── /
                                    /inventory-service ────────────┘      │        (actuator,
                                    /order-service ───────────────────────┘         docs, etc.)
                                    /payment-service
                                           │
                                           ▼
                                 Business Microservices
```

Each box above is one or more **Pods** managed by a **Deployment** (or **StatefulSet** for Kafka and PostgreSQL). A **Service** resource gives each box a stable internal address. The diagram shows the local HTTP listener (port 80 / NodePort 30080). In production, port 80 redirects to HTTPS and Envoy Gateway terminates TLS on port 443 (NodePort 30443). Spring Cloud Gateway handles internal application routing, circuit breaking, and rate limiting behind Envoy Gateway.

---

### 🔄 What Happens When Something Goes Wrong?

Kubernetes is **self-healing**:

1. A Pod crashes → Kubernetes automatically starts a replacement within seconds.
2. A Node (machine) dies → Kubernetes reschedules all Pods onto healthy Nodes.
3. Load spikes → (with autoscaling enabled) Kubernetes adds more Pod copies automatically.

This means the retail store can survive individual failures without manual intervention.

---

### 📦 Namespaces Used in This Project

| Namespace              | Purpose                                                                                                          |
|------------------------|------------------------------------------------------------------------------------------------------------------|
| `retailstore`          | All application services (catalog, order, payment, etc.) and infrastructure (Kafka, PostgreSQL, Redis, Keycloak) |
| `envoy-gateway-system` | The Envoy Gateway controller and proxy infrastructure that handles external HTTP traffic                         |

---

### 🗂️ Directory Layout at a Glance

```
deployment/k8s/
├── base/             # Core manifests shared by all environments
├── overlays/
│   ├── dev/          # Local development tweaks
│   ├── ci/           # CI/CD-specific settings (image pull policy, replica counts)
│   ├── hardening-base/ # Baseline security hardening & scheduling constraints
│   ├── staging/      # Staging environment overrides
│   ├── prod/         # Production settings (TLS, HA operators, rate limiting)
│   ├── observability/ # Tracing, metrics & Pyroscope stack
│   └── autoscaling/  # Horizontal Pod Autoscalers & KEDA ScaledObjects
```

**Kustomize** is the tool that combines the `base` with an `overlay` to produce the final set of manifests for a given environment — no template engines needed.

---


## Prerequisites

- **Docker**: Required by Kind.
- **Kind**: Used to create the local cluster.
- **kubectl** and **Kustomize**: Recent kubectl versions include Kustomize.
- **curl**, **jq**, and **sudo**: Required by the E2E validation and local host mapping.
- **Envoy Gateway**: Required for host-based application routes (see [Install Envoy Gateway and Gateway API CRDs](#install-envoy-gateway-and-gateway-api-crds)).

## Cluster Setup and Gateway API

### Local Hostnames

Map the application hostnames in `/etc/hosts` (or the Windows hosts file):

```text
127.0.0.1 retailstore.local keycloak.local api.retailstore.local jobrunr.local
```

For Minikube without `minikube tunnel`, use the Minikube IP instead of `127.0.0.1`.

### Create a Kind Cluster

The repository configuration maps host ports 80 and 443 to the Kind control-plane node:

```bash
kind create cluster --name kind \
  --config deployment/k8s/kind-config.yaml --wait 120s
```

### Install Envoy Gateway and Gateway API CRDs

Envoy Gateway is installed automatically by `deployment/k8s/deploy.sh` using `ENVOY_GATEWAY_VERSION` (default `v1.7.5`). Use a controller version that reports the observed generation on accepted policies. Envoy Gateway v1.3 does not report it.

To install or upgrade manually:

```bash
kubectl apply --server-side -f https://github.com/envoyproxy/gateway/releases/download/v1.7.5/install.yaml
kubectl wait --for=condition=Established crd/gatewayclasses.gateway.networking.k8s.io crd/gateways.gateway.networking.k8s.io crd/httproutes.gateway.networking.k8s.io crd/backendtrafficpolicies.gateway.envoyproxy.io crd/securitypolicies.gateway.envoyproxy.io --timeout=120s
kubectl wait --namespace envoy-gateway-system --for=condition=Available deployment/envoy-gateway --timeout=120s
```

### Gateway API Reconciliation and Status Verification

From the repository root, run the same read-only check used by `deploy.sh`. Pass the deployed overlay:

```bash
./deployment/k8s/verify-gateway.sh dev
```

The script fails if a required resource cannot be read or its conditions do not become current and `True` within 60 seconds. It checks `Accepted` on GatewayClass `eg` and both `Accepted` and `Programmed` on Gateway `retailstore-gateway`. Each of the four application HTTPRoutes must report both `Accepted=True` and `ResolvedRefs=True` for that Gateway in the same parent status. The check also requires `Accepted=True` on BackendTrafficPolicy `base-traffic-policy` and SecurityPolicy `jobrunr-security-policy` for that Gateway. For `prod`, it verifies the HTTPS listener and the HTTP redirect route as well.


### Health Check and Traffic Policy Model

Envoy Gateway implements traffic and resilience policies via Gateway API extension policies:
- **`BackendTrafficPolicy` (`base-traffic-policy`)**: Configures a 10s TCP connect timeout and passive health checking (outlier detection) with 5 consecutive 5xx errors, 3 consecutive gateway errors, 10s interval, 30s base ejection time, and 50% max ejection percent. Kubernetes EndpointSlices reflect standard pod readiness, and passive health checking adds automatic outlier ejection for degraded backend pods.
- **`SecurityPolicy` (`jobrunr-security-policy`)**: Enforces HTTP Basic Authentication directly at the Envoy Gateway perimeter for `jobrunr.local`.
- **Overlay Patches**: Overlays such as `staging` and `prod` patch the base traffic policy to customize HTTP timeouts (120s) and local rate limits (20 req/s per client IP) while inheriting passive health checks and connect timeouts from `base`.

## Deployment Instructions

The deployment manifests are packaged using Kustomize under `deployment/k8s/`:

- `base`: Shared resources, stateful components, Gateway API routes, and base traffic policies.
- `dev`: Local development overlay.
- `ci`: Deterministic test overlay with `IfNotPresent` image policy.
- `hardening-base`: Pod Security Standards (restricted) and baseline security constraints.
- `staging`: Staging overlay with replica tuning and traffic policy rate limiting.
- `prod`: Production overlay with high-availability operators (CloudNativePG & Strimzi Kafka) and rate limiting.
- `observability`: OTEL LGTM stack and tracing configuration.
- `autoscaling`: HorizontalPodAutoscalers for business services.

### Obtaining Images

For a Kind cluster, pull and load every `dockertmt/mmv2-<service>:0.0.1-SNAPSHOT` image:

```bash
docker pull dockertmt/mmv2-catalog-service:0.0.1-SNAPSHOT
kind load docker-image dockertmt/mmv2-catalog-service:0.0.1-SNAPSHOT --name kind
```

Repeat for config-server, api-gateway, inventory-service, order-service,
payment-service, and retail-store-webapp. The service-registry image is named
`dockertmt/mmv2-service-registry-25:0.0.1-SNAPSHOT` (note the `-25` suffix),
not the generic `mmv2-service-registry` pattern. Alternatively, build the
images locally and load those image tags into Kind.

### Deploying the Stack

To apply the `dev` overlay and wait for readiness:

```bash
cd deployment/k8s
./deploy.sh
```

To apply the CI overlay directly:

```bash
kubectl apply -k deployment/k8s/overlays/ci/
```

### Deploying the Production Overlay

For the `prod` overlay, the data tier leverages Kubernetes Operators for High Availability (CloudNativePG for PostgreSQL and Strimzi for Kafka). Operators must be installed explicitly so their CustomResourceDefinitions (CRDs) are registered before Kustomize attempts to create the custom cluster resources.

Before running the production deployment, provision a `kubernetes.io/tls` Secret named `retailstore-tls` in the `retailstore` namespace. Its certificate must be trusted by clients and the webapp and cover `retailstore.local`, `api.retailstore.local`, `keycloak.local`, and `jobrunr.local`. Use your organization's CA for these `.local` names, or configure real DNS names consistently across the routes, certificate, and OAuth settings. For example, with a certificate and private key provisioned by your CA:

```bash
kubectl create namespace retailstore --dry-run=client -o yaml | kubectl apply -f -
kubectl -n retailstore create secret tls retailstore-tls --cert=fullchain.pem --key=privkey.pem
```

Publish port 443 to NodePort 30443 for TLS termination at Envoy. Publish port 80 to NodePort 30080 for redirects to HTTPS. Ensure the retail webapp pods can resolve and reach `https://keycloak.local` through that HTTPS listener; the production overlay uses this issuer for OIDC discovery.

On upgrades, run the following in Bash before applying `prod`. Delete the old Job first so it cannot restore the mapping. Then remove only `keycloak.local` from the live webapp Deployment, keeping any other aliases. The cleanup skips the patch if the hostname is already absent; the overlay’s `hostAliases: []` does not reliably clear aliases added to the live Deployment. Stop the upgrade if any command fails.

```bash
(
  set -e -o pipefail
  kubectl -n retailstore delete job patch-webapp-hostaliases --ignore-not-found --wait=true
  patch=$(kubectl -n retailstore get deployment retail-store-webapp -o json | jq -c '
    (.spec.template.spec.hostAliases // []) as $current
    | ($current | map(
        if (.hostnames | index("keycloak.local")) != null then
          .hostnames |= map(select(. != "keycloak.local"))
          | select(.hostnames | length > 0)
        else . end
      )) as $updated
    | select($current != $updated)
    | {metadata: {resourceVersion: .metadata.resourceVersion},
       spec: {template: {spec: {hostAliases: $updated}}}}
  ')
  if [ -n "$patch" ]; then
    kubectl -n retailstore patch deployment retail-store-webapp --type=merge -p "$patch"
  fi
)
```

If the patch reports a conflict, rerun the cleanup to read the latest Deployment before applying `prod`.

Provision a separate `jobrunr-auth` Secret for production. Use `htpasswd -cs jobrunr.htpasswd jobrunr-admin` to generate an Envoy compatible `{SHA}` entry with a strong password, and store the generated file as the `.htpasswd` key:

```bash
kubectl -n retailstore create secret generic jobrunr-auth --from-file=.htpasswd=jobrunr.htpasswd
```

If upgrading an existing deployment, replace the existing Secret's data with the new `.htpasswd` entry. The production overlay excludes the local test credential.

To apply the production overlay safely:

```bash
cd deployment/k8s
./deploy.sh prod
```

**Note on Operator Sequencing (Step 4):**
The `deploy.sh prod` command performs a critical sequencing step. It explicitly runs `kubectl apply -f overlays/prod/strimzi-operator.yaml` *before* running Kustomize. Kustomize evaluates the entire resource tree and patches dynamically, which can lead to it inadvertently dropping or mis-sequencing Operator deployments when combined with global patches. By applying the operator natively first, you ensure the `Kafka` and `KafkaNodePool` Custom Resources declared in the Kustomization will successfully bind to an active operator controller.

### Teardown and Cleanup

To tear down an overlay deployment while leaving the Envoy Gateway controller running for other workloads:

```bash
cd deployment/k8s
./undeploy.sh dev
```

Use `ci`, `staging`, or `prod` for the other full application overlays.

To opt in to uninstalling Envoy Gateway release manifests as well:

```bash
UNINSTALL_ENVOY_GATEWAY=true ./undeploy.sh dev
```

## CI Workflow Validation Locally

The repository-level [Kubernetes E2E workflow](../.github/workflows/k8s-e2e.yml)
proves that a fresh Kind cluster can run and serve the stack.

The CI overlay configures gateway JWT validation with the public Keycloak issuer
and an in-cluster signing key endpoint. The gateway's liveness and readiness
GET probes require no credentials, even if decoder configuration is missing.

Reproduce the workflow locally as follows:

1. Create Kind with `deployment/k8s/kind-config.yaml`, including port mappings for 80 and 443.
2. Pull and load every published `dockertmt/mmv2-<service>:0.0.1-SNAPSHOT` image with `kind load docker-image`.
3. Install Envoy Gateway and Gateway API CRDs, then wait for its controller deployment to become available.
4. Apply `kubectl apply -k deployment/k8s/overlays/ci/`.
5. Wait for PostgreSQL, Redis, Kafka, and Keycloak; then wait for config-server and service-registry; then wait for all application deployments. Use `kubectl rollout status` and `kubectl wait --for=condition=ready pod` with explicit timeouts such as `300s`.
6. Add the local hostnames shown above to `/etc/hosts`.
7. Run the same E2E and external-access checks as CI:

```bash
./mvnw test -pl e2e-tests -DskipE2E=false -Dbase.url=http://api.retailstore.local -Dkeycloak.url=http://keycloak.local
curl --fail http://retailstore.local
CLIENT_SECRET=$(kubectl get secret webapp-oauth2-credentials -n retailstore -o jsonpath='{.data.OAUTH2_CLIENT_SECRET}' | base64 -d)
curl --fail -X POST http://keycloak.local/realms/retailstore/protocol/openid-connect/token \
  -d 'client_id=retailstore-webapp' -d "client_secret=$CLIENT_SECRET" \
  -d 'grant_type=password' \
  -d 'username=retail' -d 'password=demo-throwaway-retail-pass' | grep access_token
```

The Kubernetes workflow skips container-stop circuit-breaker induction and validates the deployed services through Gateway API instead.

## Troubleshooting

- **ImagePullBackOff**: Confirm every image was loaded into Kind and that the CI overlay uses `IfNotPresent`.
- **Config-server ordering**: Inspect init containers and config-server logs if dependent pods restart.
- **Service discovery**: Check service-registry logs and pod readiness before testing gateway routes.
- **Keycloak hostname**: Verify `keycloak.local` and `retailstore.local` resolve to the gateway address.
- **Gateway readiness**: Check the envoy-gateway controller and envoy proxy pods if host requests fail.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:eb266ae3223962dccc4371abe24d769dd1af74051896c0be1d75aec3ee3f038c -->

## CI Diagnostics

The Kubernetes E2E runner checks the catalog disruption budget and restarts the
catalog deployment before sending E2E API traffic. After the old catalog pods
are deleted, it waits for Eureka to advertise the replacement pods and restarts
the API gateway to clear its discovery caches. It then runs the Java E2E suite
against the gateway. The CI Playwright suite uses the same cluster after those
checks pass.

<!-- /coderabbit-ai-generated:v1 -->

When the workflow fails, download the `k8s-diagnostics` artifact from the failed
GitHub Actions run (or inspect `k8s-diagnostics/` locally after running
`deployment/k8s/run-k8s-e2e-local.sh`). It contains:

- `all-pods.txt`: Pod status across all namespaces.
- `warnings.txt`: Warning events across all namespaces.
- `resources.txt`: Retail Store workloads, services, events, SecretStores, ExternalSecrets, certificates, gateways, and HTTPRoutes.
- `describe-pods.txt`: Pod descriptions, conditions, and events in the `retailstore` namespace.
- `logs/<pod>.log` and `logs/<pod>.previous.log`: Current and previous container logs for every pod in `retailstore`.
- `kafka-consumer-groups.txt` and `outbox-status.txt`: Kafka consumer group state and outbox table status.

Start with pod phases and warning events, then inspect matching resource status, describe
output, and pod logs for probe failures, image errors, OOMKills, or config and
service-discovery startup failures.

## 5. Kafka Topic Inspection

| Command                                                                                                                          | Purpose                                                                                                                                                                                                          |
|----------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `kubectl exec kafka-0 -n retailstore -- /opt/kafka/bin/kafka-topics.sh --describe --topic __consumer_offsets --bootstrap-server kafka:9092` | Show detailed description (partitions, replication factor, ISR, etc.) for the `__consumer_offsets` internal topic. Useful for verifying that the replication factor matches the Kafka StatefulSet replica count. |

## Phase 1 Security Hardening & Overlays
- All base workloads have been hardened to the Pod Security restricted standard.
- Staging and Prod overlays implement advanced network policies, PDBs, Topology Spread Constraints, Pod Anti-Affinity, and cert-manager configured ingress with HTTPS enforcement.

---

## Terraform-Managed Keycloak Realm (Prod)

In the **prod overlay**, the `retailstore` Keycloak realm is managed
declaratively via Terraform instead of the static `--import-realm` ConfigMap
import used in base/dev/CI.

### How it works

1. Keycloak starts with `start` (no `--import-realm` argument).
2. After Keycloak passes its readiness probe, the **`keycloak-terraform-runner`
   Job** runs automatically.
3. The Job applies `deployment/terraform/keycloak/` using the
   official `keycloak/keycloak` provider, creating the realm, client, roles, and users
   if they do not already exist — or updating them if they differ from the
   declared state.
4. The runner then provisions seed-user passwords through Keycloak's Admin API;
   password values are never Terraform variables, attributes, or state.
5. Terraform state is stored in the `tfstate-default-keycloak-realm` Secret in
   the `retailstore` namespace. Subsequent runs are idempotent.

The provider connects to `https://keycloak:8443` and verifies the certificate
against the internal CA mounted from `keycloak-internal-ca`.

### Waiting for the Job

`deploy.sh prod` and the E2E script poll both terminal Job conditions. They
proceed only when `Complete=True`; when `Failed=True`, they immediately print
the Job description, pod status, and all container logs before exiting
non-zero. The same diagnostics are printed if neither condition is reached
within 600 seconds.

### Terraform module location

```
deployment/terraform/keycloak/
├── versions.tf      # Terraform and provider version constraints
├── providers.tf     # Keycloak + Kubernetes state backend config
├── variables.tf     # All input variables with Secret mapping documentation
├── realm.tf         # keycloak_realm resource
├── clients.tf       # keycloak_openid_client + protocol mappers
├── roles.tf         # Realm role 'user' + client role 'ADMIN'
└── users.tf         # Users raja & retail with role assignments
```

### Secrets used by the Job

| Secret                       | Key                       | Variable                         |
|------------------------------|---------------------------|----------------------------------|
| `keycloak-admin-credentials` | `KEYCLOAK_ADMIN`          | `TF_VAR_keycloak_admin_username` |
| `keycloak-admin-credentials` | `KEYCLOAK_ADMIN_PASSWORD` | `TF_VAR_keycloak_admin_password` |
| `webapp-oauth2-credentials`  | `OAUTH2_CLIENT_SECRET`    | `TF_VAR_webapp_client_secret`    |
| `keycloak-user-passwords`    | `RAJA_PASSWORD`           | `KEYCLOAK_RAJA_PASSWORD`         |
| `keycloak-user-passwords`    | `RETAIL_PASSWORD`         | `KEYCLOAK_RETAIL_PASSWORD`       |

Rotate both values in the external secret store before the first deployment of
this version. A successful runner Job applies those values through the Admin
API after Terraform has removed legacy `initial_password` data from remote
state. Confirm with `terraform state pull` from a secured runner; do not print
the state Secret in routine diagnostics.

### Troubleshooting the Terraform runner

```bash
# Check Job status
kubectl get job keycloak-terraform-runner -n retailstore

# View runner logs
kubectl logs -n retailstore \
  -l app=keycloak-terraform-runner --all-containers

# Confirm the state Secret exists (do not print its contents)
kubectl get secret tfstate-default-keycloak-realm -n retailstore
```

### Local Terraform service (Docker Compose)

Both `deployment/docker-compose.yml` and `deployment/docker-compose-tools.yml` use the `terraform` service by default to provision the Keycloak realm (`retailstore-webapp` depends on `terraform` completing, and Keycloak runs without `--import-realm`). Docker Compose pulls the pre-built runner image (`dockertmt/mmv2-keycloak-terraform-runner:0.0.1-SNAPSHOT`) from DockerHub. Run this command from the repository root to start or re-run it directly:

```bash
docker compose -f deployment/docker-compose.yml up terraform
```

To refresh the snapshot image tag from DockerHub:

```bash
# Default stack
docker compose -f deployment/docker-compose.yml pull terraform

# Tools stack
docker compose -f deployment/docker-compose-tools.yml pull terraform
```

For unpublished local runner modifications, build the runner image locally before starting Compose:

```bash
docker build -t dockertmt/mmv2-keycloak-terraform-runner:0.0.1-SNAPSHOT -f deployment/terraform/Dockerfile deployment/terraform/
```

The `terraform` service bind-mounts `/dev/null` over `/terraform/backend.tf` locally so it uses the local Terraform backend instead of requiring a Kubernetes state Secret. Terraform inputs and write-only password inputs default to local dev credentials and can be overridden via `.env`.

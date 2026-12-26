#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# bootstrap-test-vault.sh — Deploy an ephemeral Vault instance in Kind for
# testing Vault-backed External Secrets Operator (ESO) synchronization.
#
# Creates:
#   - Namespace: vault
#   - Service:   vault.vault.svc.cluster.local:8200 (HTTP dev server in-cluster)
#   - KV v2 secrets under <env>/retailstore/*
#   - Kubernetes auth mount: kubernetes-<env>
#   - Policy + Role: retailstore-<env>-eso bound to eso-<env>-vault ServiceAccount
# ---------------------------------------------------------------------------
set -Eeuo pipefail

ENV_NAME="${1:-prod}"
VAULT_NS="vault"
APP_NS="retailstore"
ROOT_TOKEN="ci-root-token"
SA_NAME="eso-${ENV_NAME}-vault"
MOUNT_PATH="kubernetes-${ENV_NAME}"
ROLE_NAME="retailstore-${ENV_NAME}-eso"

echo "=> Bootstrapping test Vault for overlay '${ENV_NAME}'..."
kubectl create namespace "$VAULT_NS" --dry-run=client -o yaml | kubectl apply -f -

cat <<EOF | kubectl apply -f -
apiVersion: rbac.authorization.k8s.io/v1
kind: ClusterRoleBinding
metadata:
  name: vault-auth-delegator
roleRef:
  apiGroup: rbac.authorization.k8s.io
  kind: ClusterRole
  name: system:auth-delegator
subjects:
  - kind: ServiceAccount
    name: default
    namespace: ${VAULT_NS}
---
apiVersion: apps/v1
kind: Deployment
metadata:
  name: vault
  namespace: ${VAULT_NS}
spec:
  replicas: 1
  selector:
    matchLabels:
      app: vault
  template:
    metadata:
      labels:
        app: vault
    spec:
      containers:
        - name: vault
          image: hashicorp/vault:1.18
          args: ["server", "-dev", "-dev-root-token-id=${ROOT_TOKEN}", "-dev-listen-address=0.0.0.0:8200"]
          ports:
            - containerPort: 8200
              name: http
          env:
            - name: VAULT_ADDR
              value: "http://127.0.0.1:8200"
          readinessProbe:
            httpGet:
              path: /v1/sys/health
              port: 8200
            initialDelaySeconds: 3
            periodSeconds: 5
---
apiVersion: v1
kind: Service
metadata:
  name: vault
  namespace: ${VAULT_NS}
spec:
  selector:
    app: vault
  ports:
    - name: http
      port: 8200
      targetPort: 8200
EOF

kubectl rollout status deployment/vault -n "$VAULT_NS" --timeout=120s

echo "=> Configuring Vault KV v2 secrets and Kubernetes auth (${MOUNT_PATH})..."
kubectl exec -n "$VAULT_NS" deploy/vault -- sh -c "
  set -e
  export VAULT_ADDR=http://127.0.0.1:8200
  export VAULT_TOKEN=${ROOT_TOKEN}

  vault auth enable -path=${MOUNT_PATH} kubernetes || true
  vault write auth/${MOUNT_PATH}/config \
    kubernetes_host=\"https://\${KUBERNETES_PORT_443_TCP_ADDR:-kubernetes.default.svc}:443\"

  vault policy write ${ROLE_NAME} - <<POLICY
path \"secret/data/${ENV_NAME}/retailstore/*\" {
  capabilities = [\"read\"]
}
POLICY

  vault write auth/${MOUNT_PATH}/role/${ROLE_NAME} \
    bound_service_account_names=${SA_NAME} \
    bound_service_account_namespaces=${APP_NS} \
    policies=${ROLE_NAME} \
    ttl=1h

  HTPASSWD_ENTRY='admin:{SHA}0DPiKuNIrrVmD8IUCuw1hQxNqZc='

  vault kv put secret/${ENV_NAME}/retailstore/config-server-credentials \
    CONFIG_SERVER_USR=dev-usr \
    CONFIG_SERVER_PWD=demo-throwaway-config-pass \
    SPRING_CLOUD_CONFIG_USERNAME=dev-usr \
    SPRING_CLOUD_CONFIG_PASSWORD=demo-throwaway-config-pass

  vault kv put secret/${ENV_NAME}/retailstore/keycloak-admin-credentials \
    KEYCLOAK_ADMIN=admin \
    KEYCLOAK_ADMIN_PASSWORD=demo-throwaway-kc-pass

  vault kv put secret/${ENV_NAME}/retailstore/postgres-credentials \
    POSTGRES_USER=appuser \
    POSTGRES_PASSWORD=demo-throwaway-pg-pass \
    username=appuser \
    password=demo-throwaway-pg-pass

  vault kv put secret/${ENV_NAME}/retailstore/app-runtime-credentials \
    APP_RUNTIME_PASSWORD=demo-throwaway-app-runtime-pass

  vault kv put secret/${ENV_NAME}/retailstore/webapp-oauth2-credentials \
    OAUTH2_CLIENT_SECRET=demo-throwaway-oauth-secret

  vault kv put secret/${ENV_NAME}/retailstore/keycloak-user-passwords \
    RAJA_PASSWORD=demo-throwaway-raja-pass \
    RETAIL_PASSWORD=demo-throwaway-retail-pass

  vault kv put secret/${ENV_NAME}/retailstore/jobrunr-auth \
    .htpasswd=\"\${HTPASSWD_ENTRY}\"

  vault kv put secret/${ENV_NAME}/retailstore/redis-credentials \
    REDIS_PASSWORD=demo-throwaway-redis-pass

  vault kv put secret/${ENV_NAME}/retailstore/s3-credentials \
    access-key=minioadmin \
    secret-key=minioadmin
"

echo "=> Test Vault bootstrap complete for '${ENV_NAME}'."

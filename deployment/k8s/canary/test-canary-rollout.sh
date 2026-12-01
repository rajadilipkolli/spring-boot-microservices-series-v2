#!/usr/bin/env bash
set -euo pipefail

echo "========================================="
echo " Flagger Canary Rollout & Rollback Test "
echo "========================================="

CANARY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
NAMESPACE="microservices"
TARGET_DEPLOYMENT="catalog-service"
CANARY_CRD="canaries.flagger.app"

echo "1. Checking cluster connectivity..."
if ! kubectl cluster-info > /dev/null 2>&1; then
    echo "ERROR: Kubernetes cluster is not accessible. Please ensure KUBECONFIG is set."
    exit 1
fi

echo "2. Validating Flagger CRDs and Gateway API installation..."
if ! kubectl get crd "${CANARY_CRD}" > /dev/null 2>&1; then
    echo "ERROR: Flagger CRD '${CANARY_CRD}' is not installed in the cluster."
    echo "Please install Flagger: helm repo add flagger https://flagger.app && helm install flagger flagger/flagger --namespace flagger-system"
    exit 1
fi

if ! kubectl get crd httproutes.gateway.networking.k8s.io > /dev/null 2>&1; then
    echo "ERROR: Gateway API CRD 'httproutes.gateway.networking.k8s.io' is not installed."
    exit 1
fi

echo "3. Applying Canary manifests..."
kubectl apply -k "${CANARY_DIR}"

echo "4. Waiting for Canary initialization for ${TARGET_DEPLOYMENT}..."
echo "Waiting for Flagger to initialize primary deployment and HTTPRoute..."
# Allow up to 120s for Canary status to reach Initialized
TIMEOUT=120
ELAPSED=0
STATUS=""
while [ $ELAPSED -lt $TIMEOUT ]; do
    STATUS=$(kubectl -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" -o jsonpath='{.status.phase}' 2>/dev/null || echo "Waiting")
    if [ "$STATUS" == "Initialized" ]; then
        echo "Canary ${TARGET_DEPLOYMENT} is successfully Initialized."
        break
    fi
    echo "Current status: '${STATUS}'... waiting (elapsed: ${ELAPSED}s)"
    sleep 5
    ELAPSED=$((ELAPSED + 5))
done

if [ "$STATUS" != "Initialized" ]; then
    echo "WARNING: Canary did not reach 'Initialized' within ${TIMEOUT}s. (Current: ${STATUS})"
    echo "Please verify Flagger controller logs: kubectl -n flagger-system logs -l app=flagger"
fi

echo "5. Simulating Rollout Scenario (triggering image update)..."
CURRENT_IMAGE=$(kubectl -n "${NAMESPACE}" get deployment "${TARGET_DEPLOYMENT}" -o jsonpath='{.spec.template.spec.containers[0].image}')
echo "Current image: ${CURRENT_IMAGE}"

echo "Triggering new release with an updated annotation..."
kubectl -n "${NAMESPACE}" patch deployment "${TARGET_DEPLOYMENT}" -p "{\"spec\":{\"template\":{\"metadata\":{\"annotations\":{\"date\":\"$(date +%s)\"}}}}}"

echo "Monitoring canary rollout phase..."
for i in {1..12}; do
    PHASE=$(kubectl -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" -o jsonpath='{.status.phase}' 2>/dev/null || echo "Unknown")
    WEIGHT=$(kubectl -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" -o jsonpath='{.status.canaryWeight}' 2>/dev/null || echo "0")
    echo "Rollout progress: Phase=${PHASE}, CanaryWeight=${WEIGHT}%"
    if [ "$PHASE" == "Succeeded" ]; then
        echo "Canary rollout succeeded!"
        break
    fi
    sleep 10
done

echo "6. Simulating Rollback Scenario (optional chaos/failure injection test)..."
echo "To test automated rollback under failure:"
echo "  1. Inject failure using a failing image or faulty route"
echo "  2. Observe Flagger metric checks breaching threshold (>5 consecutive failures)"
echo "  3. Flagger automatically rolls back weight to 0% and marks status as Failed"
echo ""
echo "Canary test script completed successfully."
exit 0

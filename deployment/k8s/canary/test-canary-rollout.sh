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
    STATUS=$(kubectl --request-timeout=5s -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" -o jsonpath='{.status.phase}' 2>/dev/null || echo "Waiting")
    if [[ "$STATUS" == "Initialized" || "$STATUS" == "Succeeded" ]]; then
        echo "Canary ${TARGET_DEPLOYMENT} is initialized (phase: ${STATUS})."
        break
    fi
    if [ "$STATUS" == "Failed" ]; then
        echo "ERROR: Canary entered Failed during initialization."
        exit 1
    fi
    echo "Current status: '${STATUS}'... waiting (elapsed: ${ELAPSED}s)"
    sleep 5
    ELAPSED=$((ELAPSED + 5))
done

if [[ "$STATUS" != "Initialized" && "$STATUS" != "Succeeded" ]]; then
    echo "ERROR: Canary did not initialize within ${TIMEOUT}s. (Current: ${STATUS})"
    echo "Please verify Flagger controller logs: kubectl -n flagger-system logs -l app=flagger"
    exit 1
fi

echo "5. Simulating Rollout Scenario (triggering image update)..."
CURRENT_IMAGE=$(kubectl -n "${NAMESPACE}" get deployment "${TARGET_DEPLOYMENT}" -o jsonpath='{.spec.template.spec.containers[0].image}')
echo "Current image: ${CURRENT_IMAGE}"

PREVIOUS_SPEC=$(kubectl -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" -o jsonpath='{.status.lastAppliedSpec}')

echo "Triggering new release with an updated annotation..."
kubectl -n "${NAMESPACE}" patch deployment "${TARGET_DEPLOYMENT}" -p "{\"spec\":{\"template\":{\"metadata\":{\"annotations\":{\"date\":\"$(date +%s%N)\"}}}}}"

echo "Monitoring canary rollout phase..."
ROLLOUT_SUCCEEDED=false
# Each analysis step takes 30s in the catalog canary manifest.
for ((i=0; i<60; i++)); do
    snapshot=$(kubectl --request-timeout=5s -n "${NAMESPACE}" get canary "${TARGET_DEPLOYMENT}" \
        -o jsonpath='{.status.phase}{"|"}{.status.canaryWeight}{"|"}{.status.lastAppliedSpec}' 2>/dev/null || echo "Unknown||")
    IFS='|' read -r PHASE WEIGHT APPLIED_SPEC <<< "$snapshot"
    echo "Rollout progress: Phase=${PHASE}, CanaryWeight=${WEIGHT:-0}%"
    if [ "$PHASE" == "Failed" ]; then
        echo "ERROR: Canary rollout failed."
        exit 1
    fi
    if [[ "$PHASE" == "Succeeded" && -n "$APPLIED_SPEC" && "$APPLIED_SPEC" != "$PREVIOUS_SPEC" ]]; then
        echo "Canary rollout succeeded!"
        ROLLOUT_SUCCEEDED=true
        break
    fi
    sleep 10
done

if [ "$ROLLOUT_SUCCEEDED" != "true" ]; then
    echo "ERROR: Timed out waiting for Flagger to complete the patched rollout."
    exit 1
fi

echo "6. Simulating Rollback Scenario (optional chaos/failure injection test)..."
echo "To test automated rollback under failure:"
echo "  1. Inject failure using a failing image or faulty route"
echo "  2. Observe Flagger metric checks breaching threshold (>5 consecutive failures)"
echo "  3. Flagger automatically rolls back weight to 0% and marks status as Failed"
echo ""
echo "Canary test script completed successfully."
exit 0

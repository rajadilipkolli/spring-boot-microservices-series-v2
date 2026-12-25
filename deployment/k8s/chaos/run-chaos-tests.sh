#!/usr/bin/env bash
set -euo pipefail

echo "========================================="
echo " Microservices Chaos Engineering Runner "
echo "========================================="

CHAOS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CHAOS_NS="microservices-chaos"
: "${APP_HEALTH_URL:?Set APP_HEALTH_URL to a reachable health endpoint for the deployed application}"

echo "Checking Kubernetes cluster connectivity..."
if ! kubectl cluster-info > /dev/null 2>&1; then
    echo "ERROR: Kubernetes cluster is not accessible. Please ensure KUBECONFIG is set."
    exit 1
fi

echo "Creating chaos namespace if not exists..."
kubectl get ns "${CHAOS_NS}" > /dev/null 2>&1 || kubectl create ns "${CHAOS_NS}"

cleanup() {
    echo "Cleaning up chaos experiments..."
    kubectl delete -k "${CHAOS_DIR}" --ignore-not-found=true
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "Applying Chaos Mesh experiments..."
kubectl apply -k "${CHAOS_DIR}"

echo "Waiting for Chaos Mesh experiments to report AllInjected=True..."
kubectl wait --for=condition=AllInjected networkchaos --all -n "${CHAOS_NS}" --timeout=60s || \
    echo "WARNING: Not all NetworkChaos resources reported AllInjected=True within 60s."
kubectl wait --for=condition=AllInjected podchaos --all -n "${CHAOS_NS}" --timeout=60s || \
    echo "WARNING: Not all PodChaos resources reported AllInjected=True within 60s."

echo "Validating steady-state SLOs (>99.9% health probe availability)..."
TOTAL_REQUESTS=100
SUCCESSFUL_REQUESTS=0
ORDER_TOTAL=0
ORDER_SUCCESS=0

for i in $(seq 1 ${TOTAL_REQUESTS}); do
    if STATUS_CODE=$(curl --silent --max-time 5 --output /dev/null --write-out "%{http_code}" "$APP_HEALTH_URL") &&
        [[ "$STATUS_CODE" == "200" ]]; then
        SUCCESSFUL_REQUESTS=$((SUCCESSFUL_REQUESTS + 1))
    fi
    if [[ -n "${ORDER_SMOKE_URL:-}" ]]; then
        ORDER_TOTAL=$((ORDER_TOTAL + 1))
        if ORDER_STATUS=$(curl --silent --max-time 5 --output /dev/null --write-out "%{http_code}" "$ORDER_SMOKE_URL") &&
            [[ "$ORDER_STATUS" == "200" || "$ORDER_STATUS" == "201" ]]; then
            ORDER_SUCCESS=$((ORDER_SUCCESS + 1))
        fi
    fi
    sleep 0.1
done

SUCCESS_RATE=$(awk "BEGIN {print ($SUCCESSFUL_REQUESTS / $TOTAL_REQUESTS) * 100}")
echo "Chaos test completed: ${SUCCESSFUL_REQUESTS}/${TOTAL_REQUESTS} health requests succeeded (${SUCCESS_RATE}% availability)."

if (( ORDER_TOTAL > 0 )); then
    ORDER_RATE=$(awk "BEGIN {print ($ORDER_SUCCESS / $ORDER_TOTAL) * 100}")
    echo "Order smoke check: ${ORDER_SUCCESS}/${ORDER_TOTAL} requests succeeded (${ORDER_RATE}%)."
    if (( ORDER_SUCCESS * 100 < ORDER_TOTAL * 95 )); then
        echo "WARNING: Order smoke success rate dropped below 95% threshold during chaos injection."
        exit 1
    fi
fi

if (( SUCCESSFUL_REQUESTS * 1000 > TOTAL_REQUESTS * 999 )); then
    echo "SUCCESS: SLOs maintained during chaos injection."
    exit 0
else
    echo "WARNING: Availability dropped below threshold during chaos injection."
    exit 1
fi

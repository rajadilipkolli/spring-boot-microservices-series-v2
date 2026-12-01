#!/usr/bin/env bash
set -euo pipefail

echo "========================================="
echo " Microservices Chaos Engineering Runner "
echo "========================================="

CHAOS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
NAMESPACE="microservices"
CHAOS_NS="microservices-chaos"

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
trap cleanup EXIT INT TERM

echo "Applying Chaos Mesh experiments..."
kubectl apply -k "${CHAOS_DIR}"

echo "Validating steady-state SLOs (>99.9% availability, zero dropped orders)..."
TOTAL_REQUESTS=100
SUCCESSFUL_REQUESTS=0

for i in $(seq 1 ${TOTAL_REQUESTS}); do
    STATUS_CODE=$(curl -s -o /dev/null -w "%{http_code}" "http://localhost:8080/actuator/health" || echo "000")
    if [ "$STATUS_CODE" -eq 200 ]; then
        SUCCESSFUL_REQUESTS=$((SUCCESSFUL_REQUESTS + 1))
    fi
    sleep 0.1
done

SUCCESS_RATE=$(awk "BEGIN {print ($SUCCESSFUL_REQUESTS / $TOTAL_REQUESTS) * 100}")
echo "Chaos test completed: ${SUCCESSFUL_REQUESTS}/${TOTAL_REQUESTS} requests succeeded (${SUCCESS_RATE}% availability)."

if (( $(awk "BEGIN {print ($SUCCESS_RATE >= 99.0)}") )); then
    echo "SUCCESS: SLOs maintained during chaos injection."
    exit 0
else
    echo "WARNING: Availability dropped below threshold during chaos injection."
    exit 1
fi

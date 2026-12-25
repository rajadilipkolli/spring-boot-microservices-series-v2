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
    echo "Verifying post-chaos recovery (RTO <= ${STATEFUL_RTO_SECONDS:-60}s)..."
    local rto_deadline=$((SECONDS + ${STATEFUL_RTO_SECONDS:-60}))
    while ! probe_health; do
        if (( SECONDS >= rto_deadline )); then
            echo "ERROR: Recovery exceeded RTO of ${STATEFUL_RTO_SECONDS:-60}s." >&2
            return 1
        fi
        sleep 5
    done
    echo "Recovery verified within RTO: $APP_HEALTH_URL returned HTTP 200."
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

echo "Checking pre-chaos baseline steady state..."
for _ in $(seq 1 3); do
    BASELINE_STATUS=$(curl --silent --max-time 5 --output /dev/null --write-out "%{http_code}" "$APP_HEALTH_URL")
    if [[ "$BASELINE_STATUS" != "200" ]]; then
        echo "ERROR: Pre-chaos baseline failed (HTTP ${BASELINE_STATUS}) at $APP_HEALTH_URL." >&2
        exit 1
    fi
done
echo "Baseline healthy (3/3 HTTP 200)."

TOTAL_REQUESTS=100
DEFAULT_ORDER_PAYLOAD='{"customerId":1,"items":[{"productCode":"P001","quantity":1,"productPrice":49.99}],"deliveryAddress":{"addressLine1":"123 Test St","addressLine2":"Apt 4B","city":"Hyderabad","state":"Telangana","zipCode":"500081","country":"India"}}'
ORDER_PAYLOAD="${ORDER_SMOKE_BODY:-$DEFAULT_ORDER_PAYLOAD}"
AUTH_ARGS=()
if [[ -n "${ORDER_AUTH_TOKEN:-}" ]]; then
    AUTH_ARGS=(-H "Authorization: Bearer ${ORDER_AUTH_TOKEN}")
fi

probe_health() {
    local status
    status=$(curl --silent --max-time 5 --output /dev/null --write-out "%{http_code}" "$APP_HEALTH_URL") &&
        [[ "$status" == "200" ]]
}

probe_order() {
    local status
    if status=$(curl --silent --max-time 5 --output /dev/null --write-out "%{http_code}" \
        -X POST "$ORDER_SMOKE_URL" \
        -H "Content-Type: application/json" \
        -H "Idempotency-Key: $1" \
        "${AUTH_ARGS[@]}" \
        -d "$ORDER_PAYLOAD"); then
        if [[ "$status" == "200" || "$status" == "201" ]]; then
            return 0
        fi
        echo "HTTP $status"
    else
        echo "curl exit code $?"
    fi
    return 1
}

wait_for_order() {
    local stage=$1 deadline=$((SECONDS + 90)) result key
    key="chaos-${stage}-$(date +%s%N)"
    while ! result=$(probe_order "$key"); do
        if (( SECONDS >= deadline )); then
            echo "ERROR: Order smoke check failed during ${stage}: ${result}." >&2
            return 1
        fi
        sleep 2
    done
    echo "Order smoke check passed during ${stage}."
}

apply_phase() {
    local phase=$1 kind=$2
    echo "Applying ${phase} experiments..."
    kubectl apply -k "${CHAOS_DIR}" -l "chaos-phase=${phase}"
    if ! kubectl wait --for=condition=AllInjected "$kind" -l "chaos-phase=${phase}" \
        -n "${CHAOS_NS}" --timeout=60s; then
        kubectl describe "$kind" -l "chaos-phase=${phase}" -n "${CHAOS_NS}" || true
        return 1
    fi
}

validate_slos() {
    local phase=$1 health_success=0 order_success=0 order_failure_reported=false result i
    echo "Validating gateway health during ${phase} experiments..."
    for ((i = 1; i <= TOTAL_REQUESTS; i++)); do
        if probe_health; then
            health_success=$((health_success + 1))
        fi
        if [[ "$phase" == network && -n "${ORDER_SMOKE_URL:-}" ]]; then
            if result=$(probe_order "chaos-${i}-$(date +%s%N)"); then
                order_success=$((order_success + 1))
            elif [[ "$order_failure_reported" == false ]]; then
                echo "First failed order smoke request (#${i}): ${result}" >&2
                order_failure_reported=true
            fi
        fi
        sleep 0.1
    done

    echo "${phase}: ${health_success}/${TOTAL_REQUESTS} health requests succeeded."
    if [[ "$phase" == network && -n "${ORDER_SMOKE_URL:-}" ]]; then
        echo "Order smoke check: ${order_success}/${TOTAL_REQUESTS} requests succeeded."
        if (( order_success * 100 < TOTAL_REQUESTS * 95 )); then
            echo "ERROR: Order smoke success rate dropped below 95% during network faults." >&2
            return 1
        fi
    fi
    if (( health_success * 1000 <= TOTAL_REQUESTS * 999 )); then
        echo "ERROR: Gateway health availability did not exceed 99.9% during ${phase} faults." >&2
        return 1
    fi
}

if [[ -n "${ORDER_SMOKE_URL:-}" ]]; then
    wait_for_order baseline
fi

# The CI overlay has one replica of each dependency. A pod outage can therefore
# make order creation impossible, while gateway health should still hold.
apply_phase outage podchaos
validate_slos outage
kubectl delete -k "${CHAOS_DIR}" -l chaos-phase=outage --timeout=60s

echo "Waiting for workloads to recover from pod faults..."
for workload in statefulset/postgresql statefulset/kafka deployment/inventory-service deployment/order-service; do
    kubectl rollout status "$workload" -n "${NAMESPACE:-retailstore}" --timeout=90s
done
if [[ -n "${ORDER_SMOKE_URL:-}" ]]; then
    wait_for_order recovery
fi

apply_phase network networkchaos
validate_slos network
echo "SUCCESS: SLOs maintained during chaos injection."

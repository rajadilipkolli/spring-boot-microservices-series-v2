#!/bin/bash

# Default values
TEST_PROFILE="standard"
BASE_URL="http://localhost:8765"
DEFAULT_USERS=40
USERS="$DEFAULT_USERS"
DURATION=300

# Parse command line arguments
while [[ $# -gt 0 ]]; do
    key="$1"
    case $key in
        -p|--profile)
            TEST_PROFILE="$2"
            shift
            shift
            ;;
        -u|--url)
            BASE_URL="$2"
            shift
            shift
            ;;
        -n|--users)
            USERS="$2"
            shift
            shift
            ;;
        -d|--duration)
            DURATION="$2"
            shift
            shift
            ;;
        -h|--help)
            echo "Gatling Performance Test Runner"
            echo "==============================="
            echo ""
            echo "Usage:"
            echo "  ./run-tests.sh [-p|--profile <profile>] [-u|--url <url>] [-n|--users <number>] [-d|--duration <seconds>] [-h|--help]"
            echo ""
            echo "Parameters:"
            echo "  -p, --profile   Test profile to run (quick, standard, extended, resilience, stress, gateway, all)"
            echo "  -u, --url       Base URL for the API Gateway (default: http://localhost:8765)"
            echo "  -n, --users     Number of users for the test (default: $DEFAULT_USERS)"
            echo "  -d, --duration  Duration of the test in seconds (default: 300)"
            echo "  -h, --help      Display this help message"
            echo ""
            echo "Set WARMUP_CA_CERT to a PEM CA bundle for a gateway using a private CA."
            echo ""
            echo "Profiles:"
            echo "  quick      ~1-2 minutes, minimal load for smoke testing"
            echo "  standard   ~3-5 minutes, balanced load for regular verification"
            echo "  extended   ~10+ minutes, sustained load for stability testing"
            echo ""
            echo "Examples:"
            echo "  ./run-tests.sh"
            echo "  ./run-tests.sh -p quick"
            echo "  ./run-tests.sh -p extended -n 100"
            exit 0
            ;;
        *)
            echo "Unknown option: $1"
            echo "Use --help for usage information"
            exit 1
            ;;
    esac
done

# CI starts the application services separately. Provision the same auth fixture as local Compose.
if [[ "${GITHUB_ACTIONS:-}" == "true" && -z "${KEYCLOAK_URL:-}" ]]; then
    compose_file="${COMPOSE_FILE:-$(dirname "${BASH_SOURCE[0]}")/../deployment/docker-compose.yml}"
    echo "Starting Keycloak and provisioning the retailstore realm..."
    if ! docker compose -f "$compose_file" up -d --wait --wait-timeout 300 keycloak ||
        ! docker compose -f "$compose_file" run --rm --no-deps terraform; then
        echo "ERROR: Could not provision the Keycloak test realm." >&2
        exit 1
    fi
fi

GATEWAY_TLS_ARGS=()
if [[ -n "${WARMUP_CA_CERT:-}" ]]; then
    GATEWAY_TLS_ARGS=(--cacert "$WARMUP_CA_CERT")
fi

# Function to check service health
check_health() {
    local service_url=$1
    local max_attempts=50
    local attempt=1
    local sleep_time=8

    echo "Checking health for $service_url..."
    while [ $attempt -le $max_attempts ]; do
        status=$(curl -s -o /dev/null -w "%{http_code}" "${GATEWAY_TLS_ARGS[@]}" "$BASE_URL$service_url")
        if [ "$status" == "200" ]; then
            echo "Service $service_url is UP!"
            return 0
        fi
        echo "Attempt $attempt/$max_attempts: $service_url is $status. Retrying in ${sleep_time}s..."
        sleep $sleep_time
        attempt=$((attempt + 1))
    done
    echo "ERROR: Service $service_url failed to become healthy after $max_attempts attempts."
    return 1
}

echo "Starting pre-flight health checks..."
SERVICES=("/actuator/health" "/catalog-service/actuator/health" "/inventory-service/actuator/health" "/order-service/actuator/health" "/payment-service/actuator/health")

for service in "${SERVICES[@]}"; do
    if ! check_health "$service"; then
        echo "Pre-flight checks failed. Aborting."
        exit 1
    fi
done
echo "All services are healthy. Proceeding with tests."

KEYCLOAK_URL="${KEYCLOAK_URL:-http://localhost:9191}"
WARMUP_TOKEN=$(curl -sS -f --connect-timeout 5 --max-time 15 -X POST "${KEYCLOAK_URL}/realms/retailstore/protocol/openid-connect/token" \
    -d "grant_type=password" \
    -d "client_id=retailstore-webapp" \
    -d "client_secret=${TF_VAR_webapp_client_secret:-demo-throwaway-oauth-secret}" \
    -d "username=retail" \
    -d "password=${KEYCLOAK_RETAIL_PASSWORD:-demo-throwaway-retail-pass}" \
    | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p' || true)
WARMUP_AUTH_ARGS=()
if [ -n "${WARMUP_TOKEN}" ]; then
    WARMUP_AUTH_ARGS=(-H "Authorization: Bearer ${WARMUP_TOKEN}")
fi

WARMUP_SECONDS="${WARMUP_SECONDS:-30}"
echo "Warming up services for ${WARMUP_SECONDS}s before Gatling measurements..."
END_WARMUP=$((SECONDS + WARMUP_SECONDS))
while [ $SECONDS -lt $END_WARMUP ]; do
    for warmup_path in \
        "/catalog-service/api/catalog?limit=10" \
        "/inventory-service/api/inventory" \
        "/order-service/api/orders" \
        "/payment-service/api/customers"; do
        remaining=$((END_WARMUP - SECONDS))
        if [ "$remaining" -le 0 ]; then
            break 2
        fi
        curl -sf -o /dev/null --connect-timeout 2 --max-time "$remaining" "${GATEWAY_TLS_ARGS[@]}" "${WARMUP_AUTH_ARGS[@]}" "${BASE_URL}${warmup_path}" || true
    done
    remaining=$((END_WARMUP - SECONDS))
    if [ "$remaining" -gt 0 ]; then
        sleep 1
    fi
done

echo "Warming up services via API Gateway /api/v1/generate endpoint..."
BATCH_ID=$(cat /proc/sys/kernel/random/uuid 2>/dev/null || uuidgen 2>/dev/null || echo "$(date +%s)-$RANDOM")
if ! curl -sS -X POST -f -m 120 --retry 3 --retry-connrefused --retry-delay 5 "${GATEWAY_TLS_ARGS[@]}" -H "Idempotency-Key: ${BATCH_ID}" "${WARMUP_AUTH_ARGS[@]}" "${BASE_URL}/api/v1/generate?batchSize=${SEED_BATCH_SIZE:-1000}"; then
    echo "WARNING: Warm-up request failed or timed out. Proceeding with tests anyway."
fi
echo "Sleeping for 10 sec for warmup processing to complete..."
sleep 10

# Set Maven command based on the selected profile
case $TEST_PROFILE in
    "quick")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DrampUsers=2 -DconstantUsers=$USERS -DrampDuration=15 -DtestDuration=$DURATION"
        echo "Running quick test profile (using users=$USERS, duration=${DURATION}s)..."
        ;;
    "standard")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DrampUsers=20 -DconstantUsers=$USERS -DrampDuration=30 -DtestDuration=$DURATION -P stress"
        echo "Running standard test profile (StressTestSimulation, users=$USERS, duration=${DURATION}s)..."
        ;;
    "extended")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DrampUsers=50 -DconstantUsers=$USERS -DrampDuration=60 -DtestDuration=$DURATION"
        echo "Running extended test profile (using users=$USERS, duration=${DURATION}s)..."
        ;;
    "resilience")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DconstantUsers=$USERS -DtestDuration=$DURATION -P resilience"
        echo "Running resilience test profile (using users=$USERS, duration=${DURATION}s)..."
        ;;
    "stress")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DconstantUsers=$USERS -DtestDuration=$DURATION -P stress"
        echo "Running stress test profile (using users=$USERS, duration=${DURATION}s)..."
        ;;
    "gateway")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DburstUsersPerSec=$USERS -DtestDuration=$DURATION -P gateway"
        echo "Running API gateway resilience tests (using burstUsersPerSec=$USERS, duration=${DURATION}s)..."
        ;;
    "all")
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DconstantUsers=$USERS -DtestDuration=$DURATION -P all"
        echo "Running all test simulations (using users=$USERS, duration=${DURATION}s)..."
        ;;
    *)
        MAVEN_PARAMS="-DbaseUrl=$BASE_URL -DrampUsers=10 -DconstantUsers=$USERS -DrampDuration=30 -DtestDuration=$DURATION"
        echo "Running default test profile (using users=$USERS, duration=${DURATION}s)..."
        ;;
esac

# Detect OS to use the correct maven wrapper
if [[ "$OSTYPE" == "msys" || "$OSTYPE" == "cygwin" || "$OSTYPE" == "win32" ]]; then
    MVNW="./mvnw.cmd"
else
    MVNW="./mvnw"
fi

# Run the tests
CMD="$MVNW clean gatling:test $MAVEN_PARAMS"
echo "Executing: $CMD"
eval $CMD
STATUS=$?

# Find the latest report by modification time (ignoring the parent directory)
LATEST_REPORT=$(ls -td target/gatling/*/ 2>/dev/null | head -n 1 | sed 's/\/$//')
if [ -n "$LATEST_REPORT" ] && [ -f "$LATEST_REPORT/index.html" ]; then
    echo "Report generated at: $LATEST_REPORT/index.html"
else
    echo "No test report found in target/gatling/."
fi

if [ $STATUS -ne 0 ]; then
    echo "Gatling tests failed with status $STATUS"
    exit $STATUS
fi

if [ -n "$LATEST_REPORT" ]; then
    BASELINE_FILE="../docs/baselines/main-baseline.json"
    THRESHOLD=10.0
    echo "Running performance regression check..."
    
    if [ ! -f "$BASELINE_FILE" ]; then
        echo "Error: Baseline file $BASELINE_FILE not found! Cannot perform regression check."
        exit 1
    fi

    if [ -f "scripts/compare-baseline.sh" ]; then
        bash scripts/compare-baseline.sh "$BASELINE_FILE" "$LATEST_REPORT" "$THRESHOLD"
        COMPARE_STATUS=$?
        if [ $COMPARE_STATUS -ne 0 ]; then
            echo "Performance regression detected! (Exit $COMPARE_STATUS)"
            exit $COMPARE_STATUS
        fi
    else
        echo "Warning: scripts/compare-baseline.sh not found, skipping regression check."
    fi
fi

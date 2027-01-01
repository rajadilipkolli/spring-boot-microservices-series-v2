#!/usr/bin/env bash
# compare-baseline.sh
#
# Parses the latest Gatling simulation.log, extracts P50/P95/P99/mean/RPS,
# then compares against a stored baseline JSON. Exits non-zero if any metric
# degrades by more than REGRESSION_THRESHOLD_PERCENT.
#
# Usage:
#   ./compare-baseline.sh [baseline_file] [results_dir] [threshold_percent]
#
# Defaults:
#   baseline_file  = docs/baselines/main-baseline.json
#   results_dir    = target/gatling
#   threshold_pct  = 15

set -euo pipefail

BASELINE_FILE="${1:-../docs/baselines/main-baseline.json}"
RESULTS_DIR="${2:-target/gatling}"
THRESHOLD="${3:-15}"
MIN_DELTA_MS="${4:-100}"

# ─────────────────────────────────────────────────────────────────────────────
# Helpers
# ─────────────────────────────────────────────────────────────────────────────
log_info()  { echo "[INFO]  $*"; }
log_warn()  { echo "[WARN]  $*"; }
log_error() { echo "[ERROR] $*" >&2; }

require() {
    command -v "$1" &>/dev/null || { log_error "Required tool '$1' not found."; exit 1; }
}

PYTHON_CMD=()
for candidate in python3 python py; do
    command -v "$candidate" &>/dev/null || continue
    candidate_cmd=("$candidate")
    if [[ "$candidate" == "py" ]]; then
        candidate_cmd+=(-3)
    fi
    if "${candidate_cmd[@]}" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 6) else 1)' &>/dev/null; then
        PYTHON_CMD=("${candidate_cmd[@]}")
        break
    fi
done

if [[ ${#PYTHON_CMD[@]} -eq 0 ]]; then
    log_error "Python 3.6 or later is required (tried python3, python, and py -3)."
    exit 1
fi

# ─────────────────────────────────────────────────────────────────────────────
# Locate the latest index.html
# ─────────────────────────────────────────────────────────────────────────────
LATEST_HTML=$(find "${RESULTS_DIR}" -name "index.html" -printf '%T@ %p\n' 2>/dev/null \
    | sort -nr | head -n1 | awk '{print $2}')

if [[ -z "${LATEST_HTML}" ]]; then
    log_error "No index.html found under ${RESULTS_DIR}"
    exit 1
fi

log_info "Parsing: ${LATEST_HTML}"

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

# ─────────────────────────────────────────────────────────────────────────────
# Extract global and per-operation stats using extract-baseline.py
# Reads js/stats.json when available, with index.html fallback for global stats.
# ─────────────────────────────────────────────────────────────────────────────
CURRENT_JSON=$("${PYTHON_CMD[@]}" "${SCRIPT_DIR}/extract-baseline.py" "${LATEST_HTML}")

log_info "Current run metrics:"
echo "${CURRENT_JSON}"

# ─────────────────────────────────────────────────────────────────────────────
# If no baseline exists yet, save the current run as the new baseline and exit
# ─────────────────────────────────────────────────────────────────────────────
if [[ ! -f "${BASELINE_FILE}" ]]; then
    log_info "No baseline found at ${BASELINE_FILE}. Saving current run as new baseline."
    mkdir -p "$(dirname "${BASELINE_FILE}")"
    echo "${CURRENT_JSON}" > "${BASELINE_FILE}"
    log_info "Baseline saved."
    exit 0
fi

log_info "Comparing against baseline: ${BASELINE_FILE}"
cat "${BASELINE_FILE}"

# ─────────────────────────────────────────────────────────────────────────────
# Compare metrics; fail if any key metric degrades beyond threshold
# ─────────────────────────────────────────────────────────────────────────────
if REGRESSION_DETECTED=$("${PYTHON_CMD[@]}" - "${BASELINE_FILE}" "${CURRENT_JSON}" "${THRESHOLD}" "${MIN_DELTA_MS}" <<'PYEOF'
import sys, json

baseline_file = sys.argv[1]
current_json  = sys.argv[2]
threshold     = float(sys.argv[3])
min_delta_ms  = float(sys.argv[4])

with open(baseline_file) as f:
    baseline = json.load(f)

current = json.loads(current_json)

metrics_to_check = ["mean_ms", "p95_ms", "p99_ms"]
regressions = []

def compare_metrics(label, base_metrics, curr_metrics, reg_prefix=""):
    for metric in metrics_to_check:
        b = base_metrics.get(metric)
        c = curr_metrics.get(metric)
        if b is None or c is None:
            continue
        if b == 0:
            continue
        delta_ms = c - b
        pct_change = (delta_ms / b) * 100.0
        is_regression = pct_change > threshold and delta_ms > min_delta_ms
        status = "REGRESSION" if is_regression else "OK"
        print(f"  {label}{metric}: baseline={b}ms  current={c}ms  change={pct_change:+.1f}%  [{status}]")
        if is_regression:
            regressions.append(f"{reg_prefix}{metric}")

print("Global metrics:")
compare_metrics("", baseline, current)

base_ops = baseline.get("operations") or {}
curr_ops = current.get("operations") or {}
if curr_ops:
    print("\nPer-operation metrics:")
    for op_name in sorted(curr_ops.keys()):
        if op_name not in base_ops:
            c = curr_ops[op_name]
            print(f"  [{op_name}] sample_count={c.get('sample_count', 0)} mean={c.get('mean_ms', 0)}ms p95={c.get('p95_ms', 0)}ms p99={c.get('p99_ms', 0)}ms  [NEW]")
            continue
        print(f"  [{op_name}]")
        compare_metrics("    ", base_ops[op_name], curr_ops[op_name], f"{op_name}.")

if regressions:
    print(f"\nREGRESSION DETECTED in: {', '.join(regressions)}")
    sys.exit(1)
else:
    print("\nAll metrics within threshold. No regression.")
    sys.exit(0)
PYEOF
); then
    COMPARE_EXIT=0
else
    COMPARE_EXIT=$?
fi

echo "${REGRESSION_DETECTED}"

if [[ ${COMPARE_EXIT} -ne 0 ]]; then
    log_error "Performance regression detected. Failing build."
    exit 1
fi

log_info "Regression check passed."

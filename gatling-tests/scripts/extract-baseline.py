#!/usr/bin/env python3
"""Extract global and per-operation metrics from a Gatling report directory.

Reads js/stats.json (Gatling 3.10+) for both global and per-operation metrics.
Falls back to parsing index.html if js/stats.json is absent.

Usage:
  extract-baseline.py <path-to-report-dir-or-index.html>
"""

from html import unescape
import json
import os
import re
import sys


def metrics_from_stats_node(node):
    num_req = node.get("numberOfRequests", {})
    total = int(num_req.get("total", 0))
    ko = int(num_req.get("ko", 0))
    error_rate_pct = round((ko / total) * 100.0, 2) if total > 0 else 0.0
    rps = float(node.get("meanNumberOfRequestsPerSecond", {}).get("total", 0.0))
    return {
        "sample_count": total,
        "ko_count": ko,
        "error_rate_pct": error_rate_pct,
        "rps": round(rps, 2),
        "mean_ms": float(node.get("meanResponseTime", {}).get("total", 0.0)),
        "p50_ms": float(node.get("percentiles1", {}).get("total", 0.0)),
        "p95_ms": float(node.get("percentiles3", {}).get("total", 0.0)),
        "p99_ms": float(node.get("percentiles4", {}).get("total", 0.0)),
    }


def collect_operations(contents, operations, prefix=""):
    for entry in contents.values():
        entry_type = entry.get("type")
        name = entry.get("name", "").strip()
        if not name:
            continue
        full_name = f"{prefix} / {name}" if prefix else name
        if entry_type == "REQUEST":
            stats = entry.get("stats")
            if stats:
                operations[full_name] = metrics_from_stats_node(stats)
        elif entry_type == "GROUP":
            sub_contents = entry.get("contents")
            if sub_contents:
                collect_operations(sub_contents, operations, full_name)


def extract_from_stats_json(stats_path):
    with open(stats_path, "r", encoding="utf-8") as f:
        root = json.load(f)

    global_stats = root.get("stats", {})
    ok_count = int(global_stats.get("numberOfRequests", {}).get("ok", 0))
    total_count = int(global_stats.get("numberOfRequests", {}).get("total", 0))

    if ok_count == 0 and total_count > 0:
        return {"error": "no_ok_requests"}, 1
    if total_count == 0:
        return {}, 0

    data = metrics_from_stats_node(global_stats)
    operations = {}
    contents = root.get("contents", {})
    if contents:
        collect_operations(contents, operations)
    if operations:
        data["operations"] = dict(sorted(operations.items()))
    return data, 0


def extract_from_index_html(html_path):
    with open(html_path, "r", encoding="utf-8", errors="replace") as f:
        html = f.read()

    def parse_cols(block):
        cols = {}
        for i in range(2, 15):
            m = re.search(
                r'<td class="value [a-z]+ col-' + str(i) + r'">([\d\.]+)</td>', block
            )
            if m:
                cols[i] = m.group(1)
        return cols

    def cols_to_metrics(cols):
        sample_count = int(cols.get(2, 0))
        ko_count = int(cols.get(4, 0))
        error_rate_pct = float(cols.get(5, 0.0))
        rps = float(cols.get(6, 0.0))
        return {
            "sample_count": sample_count,
            "ko_count": ko_count,
            "error_rate_pct": error_rate_pct,
            "rps": rps,
            "mean_ms": float(cols.get(13, 0)),
            "p50_ms": float(cols.get(8, 0)),
            "p95_ms": float(cols.get(10, 0)),
            "p99_ms": float(cols.get(11, 0)),
        }

    cols = parse_cols(html)
    sample_count = int(cols.get(2, 0))
    ok_count = int(cols.get(3, 0))

    if ok_count == 0 and sample_count > 0:
        return {"error": "no_ok_requests"}, 1
    if sample_count == 0:
        return {}, 0

    data = cols_to_metrics(cols)

    # Extract per-operation rows rendered by Gatling 3.13+ directly in index.html
    operations = {}
    group_names = {}
    # Gatling renders each group before its children, whose data-parent points to its row ID.
    for row_match in re.finditer(r'<tr\b([^>]*\sdata-parent="([^"]*)"[^>]*)>(.*?)</tr>', html, re.S):
        attrs, parent_id, row_html = row_match.groups()
        name_match = re.search(r'class="ellipsed-name">([^<]+)</span>', row_html)
        if not name_match:
            continue
        name = unescape(name_match.group(1)).strip()
        if not name:
            continue
        prefix = group_names.get(parent_id)
        op_name = f"{prefix} / {name}" if prefix else name
        if re.search(r'class="expand-button\s*"', row_html):
            row_id = re.search(r'\sid="([^"]+)"', attrs)
            if row_id:
                group_names[row_id.group(1)] = op_name
            continue
        op_cols = parse_cols(row_html)
        if op_cols:
            operations[op_name] = cols_to_metrics(op_cols)

    if operations:
        data["operations"] = dict(sorted(operations.items()))

    return data, 0


def main():
    if len(sys.argv) < 2:
        print("Usage: extract-baseline.py <report-dir-or-index.html>", file=sys.stderr)
        sys.exit(2)

    target = sys.argv[1]
    if os.path.isdir(target):
        report_dir = target
        html_path = os.path.join(report_dir, "index.html")
    else:
        html_path = target
        report_dir = os.path.dirname(target)

    stats_path = os.path.join(report_dir, "js", "stats.json")
    if os.path.isfile(stats_path):
        data, code = extract_from_stats_json(stats_path)
    else:
        data, code = extract_from_index_html(html_path)

    print(json.dumps(data, indent=2))
    sys.exit(code)


if __name__ == "__main__":
    main()

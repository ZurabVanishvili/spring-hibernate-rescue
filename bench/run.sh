#!/usr/bin/env bash
# Reproducible benchmark. Starts PostgreSQL 16 with Testcontainers (random port, removed afterwards), seeds 100k
# synthetic orders with the deterministic seeder, boots the app on a random port and measures:
#   - SQL statements per GET /orders and GET /orders/{id} (datasource-proxy)
#   - GET /orders and GET /orders/{id} latency p50/p95 (warm-up, then 3 runs; the median run is reported)
#   - bytes allocated on the request thread per GET /orders (ThreadMXBean)
#   - lost updates for 200 concurrent single-unit orders on one product
#   - 50k-product bulk import: wall time, JDBC executions, batch executions
# Output: bench/out/<label>.json, then bench/results.md is regenerated from all JSON files.
#
# Usage: bench/run.sh <label> [extra -Dbench.* overrides]
#   e.g. bench/run.sh v0-broken
#        bench/run.sh smoke -Dbench.orders=5000 -Dbench.bulkRows=2000
set -euo pipefail
cd "$(dirname "$0")/.."

label="${1:?usage: bench/run.sh <label> [-Dbench.x=y ...]}"
shift

cpu="unknown"
ram_gb="unknown"
if command -v powershell.exe >/dev/null 2>&1; then
  cpu="$(powershell.exe -NoProfile -Command '(Get-CimInstance Win32_Processor).Name' | tr -d '\r' | xargs)"
  ram_gb="$(powershell.exe -NoProfile -Command '[math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory/1GB,1)' | tr -d '\r' | xargs)"
elif [ -r /proc/cpuinfo ]; then
  cpu="$(grep -m1 'model name' /proc/cpuinfo | cut -d: -f2 | xargs)"
  ram_gb="$(awk '/MemTotal/ {printf "%.1f", $2/1048576}' /proc/meminfo)"
elif command -v sysctl >/dev/null 2>&1; then
  cpu="$(sysctl -n machdep.cpu.brand_string)"
  ram_gb="$(sysctl -n hw.memsize | awk '{printf "%.1f", $1/1073741824}')"
fi

./mvnw -B -Pbench verify -Dbench.label="$label" -Dbench.cpu="$cpu" -Dbench.ramGb="$ram_gb" "$@" \
  | grep -E '^\[bench\]|BUILD|ERROR|Tests run' || true

test -f "bench/out/$label.json" || { echo "benchmark did not produce bench/out/$label.json" >&2; exit 1; }
node bench/report.mjs

#!/usr/bin/env bash
# End-to-end demo: starts Postgres + app with docker compose, seeds synthetic data, calls every endpoint.
# Usage: demo/demo.sh [--down]      (--down removes containers and volumes at the end)
set -euo pipefail
cd "$(dirname "$0")/.."

BASE_URL="${BASE_URL:-http://localhost:${APP_PORT:-8081}}"
SEED_ORDERS="${SEED_ORDERS:-100000}"
export SEED_ORDERS

pretty() {
  if command -v jq >/dev/null 2>&1; then jq .; elif command -v python3 >/dev/null 2>&1; then python3 -m json.tool; else cat; echo; fi
}
step() { printf '\n\033[1m== %s\033[0m\n' "$*"; }

[ -f .env ] || { cp .env.example .env; echo "created .env from .env.example"; }

step "Starting postgres and app (docker compose up --wait)"
docker compose up -d --build --wait

step "Seeding ${SEED_ORDERS} synthetic orders (deterministic, COPY-based)"
docker compose --profile tools run --rm seed 2>&1 | grep -E "Seeded|ERROR" || true

step "GET /orders?size=2&sort=total,desc  (paged, sorted in the database)"
curl -fsS "$BASE_URL/orders?size=2&sort=total,desc" | pretty

step "GET /orders/1"
curl -fsS "$BASE_URL/orders/1" | pretty

step "Stock of product 1 before ordering"
curl -fsS "$BASE_URL/products/1" | pretty

step "POST /orders (2 units of product 1 for customer 1)"
curl -fsS -X POST "$BASE_URL/orders" -H 'Content-Type: application/json' \
  -d '{"customerId":1,"lines":[{"productId":1,"quantity":2}]}' | pretty

step "Stock of product 1 after ordering"
curl -fsS "$BASE_URL/products/1" | pretty

step "POST /products/bulk with 5,000 products"
body="$(awk -v run="$(date +%s)" 'BEGIN { printf "{\"products\":["; for (i = 1; i <= 5000; i++) { if (i > 1) printf ","; printf "{\"sku\":\"DEMO-%d-%d\",\"name\":\"Demo product %d\",\"price\":\"9.99\",\"stock\":10}", run, i, i } printf "]}" }')"
curl -fsS -o /dev/null -w 'HTTP %{http_code} in %{time_total}s\n' -X POST "$BASE_URL/products/bulk" \
  -H 'Content-Type: application/json' --data-binary "$body"

step "Errors are RFC 7807 ProblemDetail: unknown sort property"
curl -sS "$BASE_URL/orders?sort=secret" | pretty

step "Done"
if [ "${1:-}" = "--down" ]; then
  docker compose down -v
else
  echo "Containers are still running. Stop and remove them with: docker compose down -v"
fi

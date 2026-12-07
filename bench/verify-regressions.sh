#!/usr/bin/env bash
# Proves that every regression test fails on the v0-broken code.
# Creates a temporary git worktree at tag v0-broken, copies ONLY the regression tests (plus the SQL-capture
# test support they use) from HEAD into it, runs them with failsafe and prints a summary.
# Output: bench/out/regressions-on-v0-broken.txt
set -euo pipefail
cd "$(dirname "$0")/.."

test_root="src/test/java/io/github/zurabvanishvili/rescue"
files=(
  support/SqlCapture.java
  support/SqlCaptureConfig.java
  order/OrderListStatementCountIT.java      # D1
  order/OpenInViewDisabledIT.java           # D2
  order/ConcurrentStockDecrementIT.java     # D3
  order/OrderListPagingIT.java              # D4
  product/ProductBulkBatchingIT.java        # D5
)
tests="OrderListStatementCountIT,OpenInViewDisabledIT,ConcurrentStockDecrementIT,OrderListPagingIT,ProductBulkBatchingIT"

worktree="$(mktemp -d)/v0-broken"
git worktree add --quiet --detach "$worktree" v0-broken
trap 'git worktree remove --force "$worktree"' EXIT

for f in "${files[@]}"; do
  mkdir -p "$(dirname "$worktree/$test_root/$f")"
  git show "HEAD:$test_root/$f" > "$worktree/$test_root/$f"
done

out="bench/out/regressions-on-v0-broken.txt"
mkdir -p bench/out
(
  cd "$worktree"
  ./mvnw -B verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test="$tests" > build.log 2>&1 || true
  echo "Regression tests from $(git -C "$OLDPWD" rev-parse --short HEAD) run against v0-broken ($(git rev-parse --short HEAD))"
  echo
  grep -E "Tests run: .* -- in " build.log | sed 's/^\[[A-Z]*\] //'
  echo
  for report in target/failsafe-reports/*.txt; do
    grep -E "<<< (FAILURE|ERROR)!" -A 4 "$report" | grep -vE "^\s*at |^--$|^Tests run:" | cut -c1-240 || true
  done
) | tee "$out"

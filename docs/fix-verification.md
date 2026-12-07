# Fix verification: every regression test fails on `v0-broken`

Each fix ships with a regression test. To prove the tests detect the defect (and are not just green by
construction), `bench/verify-regressions.sh`:

1. creates a temporary git worktree at tag `v0-broken` (the broken baseline),
2. copies **only** the five regression tests and the SQL-capture test support (`SqlCapture`, `SqlCaptureConfig`)
   from `HEAD` into it, with no production code changes,
3. runs them with Failsafe against a real PostgreSQL 16 Testcontainer and saves the summary to
   [`bench/out/regressions-on-v0-broken.txt`](../bench/out/regressions-on-v0-broken.txt).

The same tests pass on `main` (`./mvnw verify`, locally and in GitHub Actions).

## Result on `v0-broken`

| Defect | Regression test | On `v0-broken` | Why it fails there | On `main` |
|---|---|---|---|---|
| D1 N+1 | `OrderListStatementCountIT` | 1 of 1 failed | GET /orders ran 19 statements for a page of 5 and 90 for a page of 50 (expected equal and ≤ 3) | passes |
| D2 Open Session In View | `OpenInViewDisabledIT` | 2 of 3 failed | with `spring.jpa.open-in-view=false`, GET /orders/{id} and GET /orders returned HTTP 500 (lazy loading outside the transaction). POST /orders passed because its graph is already loaded in the transaction | passes |
| D3 Lost update | `ConcurrentStockDecrementIT` | 1 of 1 failed | 48 concurrent single-unit orders all returned 201, but stock decreased by only 7 | passes |
| D4 In-memory paging | `OrderListPagingIT` | 2 of 3 failed | 300 `Order` entities were loaded for a page of 20; the `(created_at, id)` / `(total, id)` sort indexes did not exist. The ordering test passed: in-memory sorting was correct, only expensive | passes |
| D5 No JDBC batching | `ProductBulkBatchingIT` | 1 of 2 failed | 200 products were written as 200 single, non-batched INSERTs. The id-collision guard passed (IDENTITY cannot collide) | passes |

Exact numbers in the "why" column come from the run saved in `bench/out/regressions-on-v0-broken.txt`; D3's
count varies between runs because it depends on thread scheduling.

## Raw output (excerpt)

```text
Tests run: 1, Failures: 1, Errors: 0, Skipped: 0 <<< FAILURE! -- in ...ConcurrentStockDecrementIT
Tests run: 3, Failures: 2, Errors: 0, Skipped: 0 <<< FAILURE! -- in ...OpenInViewDisabledIT
Tests run: 3, Failures: 2, Errors: 0, Skipped: 0 <<< FAILURE! -- in ...OrderListPagingIT
Tests run: 1, Failures: 1, Errors: 0, Skipped: 0 <<< FAILURE! -- in ...OrderListStatementCountIT
Tests run: 2, Failures: 1, Errors: 0, Skipped: 0 <<< FAILURE! -- in ...ProductBulkBatchingIT

ConcurrentStockDecrementIT.concurrentOrdersDoNotLoseStockUpdates
  [stock decrement must equal units sold (48 orders created)] expected: 48 but was: 7
OpenInViewDisabledIT.orderDetailsRenderWithExplicitFetchPlan
  Expected status code <200> but was <500>.
OpenInViewDisabledIT.orderListRenders
  Expected status code <200> but was <500>.
OrderListPagingIT.loadsOnlyTheRequestedPageFromTheDatabase
  [Order entities loaded for one page of 20] expected: 20L but was: 300L
OrderListPagingIT.sortColumnsAreIndexed
  Expecting any element of: ["CREATE UNIQUE INDEX orders_pkey ON public.orders USING btree (id)", ...
OrderListStatementCountIT.statementCountDoesNotGrowWithPageSize
  [statements for a page of 50: [select ... from orders o1_0, select ... from customers c1_0 where c1_0.id=?, ...]]
  expected: 19 but was: 90
ProductBulkBatchingIT.bulkImportIsSentInJdbcBatches
  [INSERT executions] Expecting all elements of:
  [Execution[sql=insert into products (name,price,sku,stock) values (?,?,?,?), batch=false, batchSize=1], ...
```

Reproduce: `bench/verify-regressions.sh` (needs Docker and Java 21).

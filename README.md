# spring-hibernate-rescue

[![CI](https://github.com/ZurabVanishvili/spring-hibernate-rescue/actions/workflows/ci.yml/badge.svg)](https://github.com/ZurabVanishvili/spring-hibernate-rescue/actions/workflows/ci.yml)

A rushed Spring Boot / JPA orders API with five classic production defects. Each defect is diagnosed, fixed on
its own branch, proven by a regression test that fails on the broken code, and measured before and after with a
reproducible benchmark.

## 1. Summary

**Problem.** The baseline (tag [`v0-broken`](https://github.com/ZurabVanishvili/spring-hibernate-rescue/tree/v0-broken))
works and its own tests pass, but it hides five defects that only show up under data volume or concurrency:
N+1 selects, Open Session In View masking lazy loading, lost stock updates, in-memory paging and sorting,
and IDENTITY ids that silently disable JDBC batching.

**Solution.** One branch per defect (`fix/01` … `fix/05`), each merged with `--no-ff`. Every fix targets the root
cause (fetch plan, transaction boundary, optimistic locking, database paging, sequence ids) and ships with a
Testcontainers regression test. `bench/verify-regressions.sh` runs those tests against `v0-broken` and records that
they fail there ([docs/fix-verification.md](docs/fix-verification.md)).

**Result.** Measured with `bench/run.sh` on 100,000 synthetic orders (full numbers and method in
[bench/results.md](bench/results.md)):

| Defect | Before → after |
|---|---|
| D1 N+1 | 104 → 2 SQL statements per GET /orders (3 on final main, with database paging) |
| D2 Open Session In View | `open-in-view` true → false; 4 → 1 SQL statement per GET /orders/{id} |
| D3 Lost update | 162 → 0 lost stock decrements in 200 concurrent orders (contended requests that exhaust 5 retries now get 409) |
| D4 In-memory paging | GET /orders p95 1,076.2 ms → 25.3 ms; 121.5 MB → 0.3 MB allocated per request |
| D5 No batching | 50,000-product import 33,720.8 ms → 4,032.2 ms; 50,000 → 1,000 INSERT round trips |

## 2. Architecture

![Architecture](docs/architecture.png)

Source: [docs/architecture.mmd](docs/architecture.mmd). Layers: controller → service → Spring Data repository.
Services return records (DTOs), never entities. PostgreSQL 16 schema is owned by Flyway (`V1`–`V4`).

## 3. Quick start

Requirements: Docker (Compose v2), bash, curl. Java 21 only for running the tests and the benchmark.

```bash
cp .env.example .env                                # set POSTGRES_PASSWORD
docker compose up -d --build --wait                 # Postgres on :5434, app on :8081
docker compose --profile tools run --rm seed        # 100k synthetic orders (deterministic, COPY)
demo/demo.sh                                        # calls every endpoint and prints the responses
docker compose down -v                              # stop and remove containers and volumes
```

`demo/demo.sh` performs the first three steps itself if needed (`demo/demo.sh --down` also tears down).

Endpoints:

| Method | Path | Notes |
|---|---|---|
| GET | `/orders?page=0&size=20&sort=createdAt,desc` | Paged; sort by `id`, `createdAt` or `total`; includes customer name and lines |
| GET | `/orders/{id}` | One order with customer and lines |
| POST | `/orders` | `{"customerId":1,"lines":[{"productId":1,"quantity":2}]}`; decrements stock; 409 on insufficient stock or exhausted retries |
| POST | `/products/bulk` | `{"products":[{"sku":"A-1","name":"…","price":"9.99","stock":10}]}` (up to 100,000) |
| GET | `/products/{id}` | Current stock |

Errors are RFC 7807 `application/problem+json` (`/problems/not-found`, `/problems/bad-request`,
`/problems/insufficient-stock`, `/problems/concurrent-update`, `/problems/data-conflict`).

Benchmark: `bench/run.sh <label>` (needs Docker and Java 21; it runs much longer on `v0-broken`, where D4 and D5 make every request slow).

## 4. How it is tested

- `./mvnw verify` runs unit tests (Surefire) and integration tests (Failsafe). Integration tests start a real
  PostgreSQL 16 with Testcontainers, apply the Flyway migrations, boot the app on a random port and call it with
  REST Assured. No H2 and no persistence mocks.
- SQL is observed with [datasource-proxy](https://github.com/jdbc-observations/datasource-proxy): tests count JDBC
  round trips and batch executions per request.
- Regression tests, one per defect:

| Defect | Test | Asserts |
|---|---|---|
| D1 | `OrderListStatementCountIT` | statements for GET /orders are the same for page size 5 and 50, and ≤ 3 |
| D2 | `OpenInViewDisabledIT` | with `spring.jpa.open-in-view=false` all order endpoints return 2xx; GET /orders/{id} is exactly 1 statement |
| D3 | `ConcurrentStockDecrementIT` | 48 orders from 16 threads released by a `CountDownLatch`: stock decrement == units ordered; failures are only 409 ProblemDetails |
| D4 | `OrderListPagingIT` | Hibernate statistics: 20 `Order` entities loaded for a page of 20 out of 300; SQL has OFFSET/FETCH; sort indexes exist |
| D5 | `ProductBulkBatchingIT` | 200 products are inserted in 4 `executeBatch` calls of 50; new ids do not collide with seeded ones |

- Each regression test fails on `v0-broken`: see [docs/fix-verification.md](docs/fix-verification.md), produced by
  `bench/verify-regressions.sh`.
- CI: GitHub Actions runs `./mvnw verify` on `ubuntu-latest` with Java 21 on every push and pull request.

## 5. Results

Numbers come from `bench/run.sh` (generated into [bench/results.md](bench/results.md); this table is rendered from
the same JSON by `bench/readme-table.mjs`). "After" is a re-run right after the fix branch was merged into `main`;
fixes are cumulative.

<!-- results:start -->
| Defect | Symptom | Root cause | Fix | Before → after (bench/results.md) | Commit |
|---|---|---|---|---|---|
| D1 N+1 selects | GET /orders runs one query per customer, order's lines and product on the page | Lazy associations walked one entity at a time while mapping DTOs | Page ids, then one query with an entity graph (customer, lines, lines.product) | SQL statements per GET /orders (page of 20): 104 → 2 | [41babb7](https://github.com/ZurabVanishvili/spring-hibernate-rescue/commit/41babb71f1e49becc9a85748eda1373ecfb062c2) |
| D2 Open Session In View | With open-in-view=false, GET /orders/{id} fails with LazyInitializationException (HTTP 500) | Entities left the transaction; the controller lazy-loaded them only because OSIV kept the session open | open-in-view=false, DTO mapping inside the service transaction, explicit entity-graph fetch plan | spring.jpa.open-in-view: true (Spring Boot default) → false<br>SQL statements per GET /orders/{id}: 4 → 1 | [14c678f](https://github.com/ZurabVanishvili/spring-hibernate-rescue/commit/14c678fa13989ca8cbb8caa433bccdef78f49699) |
| D3 Lost update | Concurrent orders all succeed but stock drops by less than the units sold | Read-modify-write of Product.stock without any locking | @Version optimistic locking, bounded retry (5 attempts), then 409 ProblemDetail | Lost stock updates, 200 concurrent orders (median run): 162 → 0<br>Orders created / 409 responses (median run): 200 / 0 → 111 / 89 | [7bf0cac](https://github.com/ZurabVanishvili/spring-hibernate-rescue/commit/7bf0cac02e04156e2feee4ec91934f795e3c40ad) |
| D4 In-memory paging | GET /orders slow and allocation-heavy; cost grows with table size, not page size | findAll() of every order, then sort and subList in Java | Pageable ids query + count query in PostgreSQL, whitelisted sort, (column, id) indexes (Flyway V3) | GET /orders p50 latency: 801.1 ms → 19.1 ms<br>GET /orders p95 latency: 1,076.2 ms → 25.3 ms<br>Heap allocated per GET /orders (median request): 121.5 MB → 0.3 MB | [0f77a8d](https://github.com/ZurabVanishvili/spring-hibernate-rescue/commit/0f77a8d06ab16ea80f9262db21fa83a4de37c794) |
| D5 No JDBC batching | POST /products/bulk sends one INSERT round trip per row despite batch_size=50 | IDENTITY ids force Hibernate to execute each INSERT immediately, which disables batching | Pooled SEQUENCE (allocationSize 50, Flyway V4), batch_size 50, order_inserts | POST /products/bulk, 50,000 rows: 33,720.8 ms → 4,032.2 ms<br>INSERT round trips for 50,000 rows: 50,000 → 1,000<br>JDBC batch executions (rows in batches): 0 (0) → 1,000 (50,000) | [bf4e6a1](https://github.com/ZurabVanishvili/spring-hibernate-rescue/commit/bf4e6a1b83267d1f05f95868423660ef7f49c43d) |
<!-- results:end -->

Machine: 12th Gen Intel Core i7-12700H (20 logical cores), 31.7 GB RAM, Windows 11, Docker Desktop 29.9.3 with 7.8 GB. Developer workstation; other workloads may have been running. Latency: 20 warm-up requests,
3 runs of 50 requests, median run reported.

![Before/after chart](docs/before-after.png)

![Cover: five defects, before and after](docs/cover.png)

## 6. Design decisions and trade-offs

- **Page ids first, then fetch the graph (D1, D4).** A collection fetch join combined with `setMaxResults` makes
  Hibernate paginate in memory (HHH90003004). Paging over `select o.id` and then loading those ids with one
  `@EntityGraph` query keeps both the paging and the fetch in SQL: 3 statements per page (ids, count, graph).
  A pure DTO projection would avoid entities altogether, but lines are a collection, so it would still need a
  second query; the entity graph keeps the mapping code simple.
- **Open Session In View off (D2).** Responses are built inside `@Transactional` service methods, so a lazy
  association touched outside a transaction fails fast in tests instead of issuing hidden queries in the view
  layer. Every read path now has an explicit fetch plan.
- **Optimistic locking with bounded retry (D3).** `@Version` turns a silent lost update into a detectable conflict.
  Each attempt runs in its own transaction (`TransactionTemplate`, since a retry inside one transaction would
  reuse a stale persistence context). After 5 attempts the client gets 409 and may retry. Trade-off: on a single
  very hot product many requests can still end in 409 (see D3 in the results); an atomic
  `update … set stock = stock - ? where stock >= ?` or `SELECT … FOR UPDATE` would serialize instead of failing,
  at the cost of holding row locks.
- **Sort whitelist and tie-breaker (D4).** Only `id`, `createdAt` and `total` are sortable; each has an index on
  `(column, id)`, and `id` is appended in the same direction so OFFSET paging is stable. OFFSET still gets slower on
  very deep pages; keyset pagination would fix that but changes the API contract.
- **Pooled sequence for products (D5).** `allocationSize = 50` matches `INCREMENT BY 50` (Hibernate validates the
  match). Only `products` was migrated, because it is the bulk-write path; orders keep IDENTITY. The sequence costs
  one `nextval` per 50 rows. `reWriteBatchedInserts=true` on the PostgreSQL driver would compress batches further
  and was left out to keep the fix to one variable.
- **Seeding outside the API.** The seeder writes with `COPY` and a fixed random seed, so every benchmark run starts
  from identical data (100,000 orders loaded in 17.6–21.3 s across the six benchmark runs; `seed.millis` in `bench/out/*.json`).

## 7. Tech stack

Java 21 · Spring Boot 3.5.16 (Web, Data JPA, Validation, Actuator) · Hibernate 6 · PostgreSQL 16 · Flyway ·
JUnit 5 · AssertJ · REST Assured · Testcontainers · datasource-proxy · Maven wrapper · Docker Compose ·
GitHub Actions · Playwright and mermaid-cli (images).

Synthetic data only.

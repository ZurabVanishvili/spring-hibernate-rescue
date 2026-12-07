# Upwork portfolio entry

## Title

Spring Boot / Hibernate rescue: 5 production defects fixed and measured

## Case study

<!-- case-study:start -->
**Problem:** A Spring Boot orders API passed its tests but hid five JPA defects: N+1 queries, Open Session In View, lost stock updates, in-memory paging and disabled JDBC batching.

**Solution:** Fixed each root cause on its own branch, with a Testcontainers regression test that fails on the original code and a reproducible benchmark on 100,000 synthetic orders.

**Results:** GET /orders p95 1,076.2 ms to 25.3 ms; SQL statements per page 104 to 2; lost stock updates 162 to 0; 50,000-row import 33,720.8 ms to 4,032.2 ms.

**Stack:** Java 21, Spring Boot 3.5, Hibernate 6, PostgreSQL 16, Flyway, Testcontainers, Docker, GitHub Actions.
<!-- case-study:end -->

Word count: 101 (counted with `node -e` over the text between the case-study markers, splitting on whitespace).
All numbers are from [bench/results.md](../bench/results.md) (v0-broken → after the fix merge).

## Skill tags

1. Spring Boot
2. Hibernate
3. Java
4. PostgreSQL
5. Performance Optimization

## Media to upload

| Order | File | What it shows |
|---|---|---|
| Cover | [docs/cover.png](cover.png) (1600x1200) | The five defects with before → after numbers |
| 2 | [docs/before-after.png](before-after.png) (1600x1013) | Before/after bars per defect, from bench/out/*.json |
| 3 | [docs/architecture.png](architecture.png) (1568x1560) | Layers, database and how it is verified |
| Video | none | — |

Repository link: https://github.com/ZurabVanishvili/spring-hibernate-rescue

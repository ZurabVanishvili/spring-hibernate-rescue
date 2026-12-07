# CLAUDE.md

Working rules for this repository (humans and AI assistants alike).

## Stack
- Java 21, Spring Boot 3.5.x (not 4.x), Maven wrapper (`./mvnw`), PostgreSQL 16, Flyway.
- Tests: JUnit 5, AssertJ, REST Assured, Testcontainers with a real PostgreSQL. No H2, no persistence mocks.
- Docker Compose for local runs (project `hibernate-rescue`, app on 8081, Postgres on 5434).
- CI: GitHub Actions runs `./mvnw verify` on ubuntu-latest with Java 21.

## Code style
- Layered: controller -> service -> repository.
- Records for DTOs. Entities never leave the service layer in API responses.
- Constructor injection only. Bean Validation on request DTOs.
- Errors are RFC 7807 `ProblemDetail` responses.
- Simple, production-quality code. No speculative abstractions.

## Data
- Synthetic data only. No real company, employer or bank names.
- Schema changes go through Flyway migrations in `src/main/resources/db/migration`.

## Numbers
- Never invent numbers. Every metric in README/docs comes from a script in this repo that was actually run
  (`bench/run.sh`). If something could not be measured, write `[PLACEHOLDER: what/how to measure]`.
- Latency: warm-up first, at least 3 runs, report the median run. Record the machine in `bench/results.md`.

## Git
- Small conventional commits (feat:, fix:, test:, docs:, chore:, ci:, perf:), one logical change each.
- Fix commits explain symptom -> root cause -> fix in the body.
- Every fix ships with a regression test that fails before and passes after.
- No AI attribution trailers. No secrets; use `.env.example`.

## Before you finish
- `./mvnw verify` must pass.

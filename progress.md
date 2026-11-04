# Linkly project progress

Use this as a short handoff; `requirement.md` and `design.md` remain the project
source of truth.

## Working agreement

- Work on one milestone at a time; do not begin the next until the user says "next".
- Before code changes, give a plan of at most 8 bullets and wait for "go".
- The user may ask for explanations and review; keep them concise and concrete.
- Never display or commit local `.env` values or other secrets.

## Milestones

### M0 — Repository skeleton

- Added Spring Boot/Maven backend, Vite React/TypeScript frontend, Docker Compose
  for Postgres 16, Redis 7, and backend, Flyway V1, Actuator health, CI workflow,
  `.env.example`, `.gitignore`, and README setup.
- Verified Compose health returned `{"status":"UP"}` at the time.

### M1 — Data model and ID generation

- Added Flyway V2 for users, links, click events, daily stats, refresh tokens, and
  `link_id_seq`.
- Added `User`/`Link` entities and repositories; Base62 encoder and sequence
  scramble generator; unit tests.
- `mvn -B verify` passed; unit tests passed. Testcontainers migration test was
  skipped because this Windows/Docker Desktop setup was not detected by
  Testcontainers. Flyway V2 and Hibernate validation were separately verified
  through the Compose backend.

### M2 — Authentication (implemented; integration-test verification pending)

- Added registration/login/refresh/logout endpoints, request/response DTOs,
  BCrypt, HS256 JWT access tokens (15 minutes), 30-day refresh tokens stored only
  as SHA-256 hashes, stateless Spring Security, CORS config, ProblemDetail auth
  errors, and springdoc Swagger endpoints.
- Refresh rotates tokens. Reuse of a revoked token revokes all refresh tokens for
  that user. The refresh transaction commits revocation before returning 401.
- Tokens are returned as JSON; frontend is expected to keep them in memory.
- Auth code is organized under `auth/controller`, `dto`, `entity`, `exception`,
  `jwt`, `repository`, `security`, `service`, and `util`; shared security config
  is under `common/security`.
- `mvn -B clean verify` passed, but all 7 Testcontainers integration tests were
  skipped because Testcontainers cannot detect Docker Desktop. Live Compose
  smoke tests passed for registration/login, wrong password, expired JWT,
  refresh rotation/reuse, per-user revocation isolation, logout, and Swagger.
- A Hibernate/PostgreSQL `CHAR(64)` mapping mismatch was fixed with
  `@JdbcTypeCode(SqlTypes.CHAR)`.

## Local setup reminders

- Copy `.env.example` to `.env`; configure `POSTGRES_PASSWORD` to match the
  existing local database volume. Changing it in `.env` does not change an
  initialized PostgreSQL role password.
- Generate a private `JWT_SECRET` of at least 32 bytes. Keep all local secret
  values private; do not put them in this file or paste them into chat.
- Keep `ID_SCRAMBLE_KEY` stable. It must be a positive odd integer not divisible
  by 31. Do not copy a public/example key into deployment.
- The backend has previously been stopped after smoke testing. Check
  `docker compose ps` before assuming it is running.
- Testcontainers issue is environmental: Docker Desktop's engine/API metadata is
  not recognized by the current Testcontainers client. `mvn verify` can therefore
  pass while integration tests are skipped; inspect the test summary.

## Current working tree

- Milestone changes are uncommitted. Preserve all existing edits and user changes;
  do not reset or discard files.
- The current task is documenting progress. Next implementation milestone is M3
  only after the user explicitly says "next" and approves its plan.

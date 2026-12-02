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

### M2 — Authentication (implemented; integration tests verified)

- Added registration/login/refresh/logout endpoints, request/response DTOs,
  BCrypt, HS256 JWT access tokens (15 minutes), 30-day refresh tokens stored only
  as SHA-256 hashes, stateless Spring Security, CORS config, ProblemDetail auth
  errors, and springdoc Swagger endpoints.
- Refresh rotates tokens. Reuse of a revoked token revokes all refresh tokens for
  that user. The refresh transaction commits revocation before returning 401.
- Tokens are returned as JSON. The access token stays in memory; the frontend
  stores the rotating refresh token in `sessionStorage` so a page reload in the
  same tab can restore the session.
- Auth code is organized under `auth/controller`, `dto`, `entity`, `exception`,
  `jwt`, `repository`, `security`, `service`, and `util`; shared security config
  is under `common/security`.
- Initial verification skipped the 6 auth Testcontainers tests; they now run and
  pass with Testcontainers 1.21.4. Live Compose smoke tests also passed for
  registration/login, wrong password, expired JWT, refresh rotation/reuse,
  per-user revocation isolation, logout, and Swagger.
- A Hibernate/PostgreSQL `CHAR(64)` mapping mismatch was fixed with
  `@JdbcTypeCode(SqlTypes.CHAR)`.

### M3 — Create and manage links (implemented; integration tests verified)

- Added owner-scoped create, list/search/pagination, detail, PATCH update, and
  soft-delete endpoints under `/api/links`, all requiring the M2 access token.
- Generated codes use `link_id_seq`; custom aliases consume only the sequence ID.
  The unique database constraint decides alias races and conflicts return 409.
- Added URL validation for HTTP(S), valid syntax/host, length <= 2048, Linkly's
  configured host (default localhost), and resolved loopback/private/link-local
  addresses. Added custom-alias format and reserved-word validation.
- PATCH semantics: omitted field preserves existing value; `expiresAt: null`
  clears expiry; non-null timestamps must be in the future. Soft-deleted links
  are hidden from management endpoints while their code remains reserved.
- Added unit tests for alias and URL validation and Testcontainers integration
  coverage for CRUD, ownership, paging/search/sort, expiry, reserved aliases,
  uniqueness and 50 concurrent creates.
- Initial M3 verification with Testcontainers 1.21.3 skipped Docker-backed tests.
- Live isolated Compose smoke tests passed for generated/custom codes, duplicate
  alias 409, paging/search, foreign-owner 404, explicit-null expiry clearing,
  soft delete, health, and Swagger. A separate live 50-request race produced one
  201 and 49 409 responses. The isolated test stack and its temporary volume
  were removed; the existing project database volume was not touched.

### M4 — Redirects with two-level cache (implemented; integration tests verified)

- Added public `GET /{code}` redirects: 302 for active links, 404 for unknown
  codes, and 410 for expired, disabled, or soft-deleted links. Error responses
  use RFC 7807 ProblemDetail.
- Implemented cache-aside lookup in `redirect`: Caffeine L1 (10,000 entries,
  active TTL 60 seconds, negative TTL 30 seconds), Redis L2 (one-hour active
  TTL, 30-second negative TTL), then PostgreSQL. Caffeine's atomic `get`
  coalesces concurrent loads for the same uncached code.
- Cache entries contain the destination, expiry, enabled flag, and deletion
  timestamp. Expiry/state checks occur after cache lookup. Link update/delete
  evict both levels only after the database transaction commits. Creation also
  evicts a negative entry, so a recently missed custom alias works immediately.
- Added Micrometer `cache.hit{level=l1|l2}`, `cache.miss`, and
  `redirect.latency` metrics, exposed at `/actuator/prometheus`.
- Added Testcontainers Redis and integration tests for cache miss, L1 hit, L2
  hit, unknown-code negative cache, expiry, disabled/deleted links, update
  invalidation, and Prometheus metric output.
- Updated README setup/package structure and metrics endpoint documentation.
- Verified with JDK 25: `mvn -B -ntp clean verify` passed; 34 tests run, 0
  failures, 0 errors, 0 skipped. The link integration class starts PostgreSQL
  and Redis containers.

### M5 — Click analytics (implemented and verified)

- Added nonblocking redirect event capture to a bounded 10,000-event queue;
  visitor addresses are salted and hashed before enqueueing, and only successful
  redirects are recorded.
- Added a background batch writer (up to 500 records, polling at most every
  five seconds), User-Agent browser/device classification, persistence-failure
  and queue-drop counters, and transactional PostgreSQL batch inserts with
  incremental daily rollup upserts.
- Added Flyway V3 dimension rollups for referrers, browsers, and devices. Daily
  UTC totals and dimensions are upserted before deleting raw events older than
  30 days; dimension rows older than 90 days are cleaned up.
- Added authenticated `GET /api/links/{code}/stats` with owner-scoped 404s,
  daily totals, top dimensions, zero-filled days, and a 90-day range limit.
- Added queue capacity/batch-size and salted-hash unit tests, plus Testcontainers
  integration cases for redirect capture, owner isolation, range validation,
  expired-event rollup, and rollup idempotency.
- With Docker available and JDK 25, `mvn -B -ntp clean verify` passed: 41 tests,
  0 failures, 0 errors, and 0 skipped. The Testcontainers PostgreSQL/Redis
  integration suites ran, including all 15 link tests.

### M6 — Rate limiting (implemented and verified)

- Added Bucket4j token buckets with a bounded Caffeine bucket cache. Registration
  is limited to 60 requests/hour per IP, login to 10 requests/15 minutes per IP
  and normalized email, and link creation to 20 requests/hour per user.
- Redirect requests are excluded. Rejections return RFC 7807 ProblemDetail with
  status 429 and `Retry-After`; Micrometer records rejections using endpoint-only
  labels.
- Added integration tests for registration/login/link-creation limits, separate
  identities, bucket refill, redirect exclusion, and rejection metrics.
- The existing 50-way alias-race integration test now sets a high test-only
  link-creation limit so it continues testing database uniqueness independently
  of the production rate limit.
- With Docker available and JDK 25, `mvn -B -ntp clean verify` passed: 44 tests,
  0 failures, 0 errors, and 0 skipped.

### M7 — Frontend (implemented and verified)

- Added the React/Vite/TypeScript application with a responsive dark-studio
  visual style, authentication pages, protected routing, dashboard link
  management, link analytics, and a not-found page.
- Added a typed API client with an in-memory access token, a refresh token
  persisted in `sessionStorage`, and single-flight refresh/retry behavior.
  Reloads restore the session; the refresh token is cleared on sign-out or
  server rejection.
- Dashboard short links use the configured API/backend origin, so local clicks
  reach the redirect endpoint rather than Vite's not-found route.
- Added a dashboard delete action with confirmation, API error display, and
  link-list refresh; deleted codes remain reserved by the backend's soft-delete
  contract.
- Added focused Vitest coverage for authentication, dashboard, link details,
  not-found navigation, and concurrent/failed token refresh.
- Standalone validation passed: dependency install, production build, lint,
  all 12 tests (5 files), and an HTTP 200 probe of `/register`.
- After the short-link URL correction and delete UI, build and lint passed and
  all 15 tests passed (5 files); tests cover the backend-origin URL and delete
  confirmation/success/error paths.
- After adding refresh-session restoration across page reloads, all 19 frontend
  tests passed (6 files), lint passed, and the production build passed. The
  latest JUnit report is `frontend/test-evidence/m7-vitest.xml`.
- A live Compose smoke flow verified registration/login, link creation, 302
  redirect, link details, and stats; backend Actuator health returned UP.
- Evidence and the repeatable validation plan are in
  `frontend/test-evidence/M7-verification.md` and
  `frontend/.tsupgrader/runtime-validation/`.
- Recharts reports a non-failing zero-dimension warning under JSDOM; the
  analytics chart test passes. The Playwright child was unavailable, so the
  browser-flow check used the documented HTTP-probe fallback.

### Testcontainers resolution

- Pinned Testcontainers to 1.21.4 in `backend/pom.xml`. Version 1.21.3 could not
  detect Docker Desktop on this Windows machine; 1.21.4 connected and ran tests.
- Updated the M2 auth integration assertion for `GET /api/links`: M3 implements
  the route, so an authenticated request now correctly returns an empty 200
  response rather than the old expected 404.
- The final M4 verification passed with 34 tests run, 0 failures, 0 errors, and
  0 skipped. The Docker-backed auth, migration, and link integration tests all
  executed.
- The Flyway Maven metadata 401 warning may still appear; it did not prevent the
  build or tests.

### M8 — Quality, load testing, and observability (implemented and verified)

- Added JaCoCo gates for at least 70% overall line coverage and 100% coverage
  for link ID generation and URL validation. The latest `mvn -B -ntp clean
  verify` passed all 52 tests with 0 failures, errors, or skips; overall line
  coverage was 88.86%, and the required classes reached 100%.
- Added a request-ID filter that validates or generates `X-Request-ID`, places
  it in MDC, echoes it in responses, and logs server errors. Log patterns carry
  request, trace, and span IDs.
- Added Micrometer/OpenTelemetry tracing and optional local Prometheus, Grafana,
  and Jaeger Compose services. A runtime check returned backend health UP,
  echoed a supplied request ID, scraped Prometheus successfully, found the
  provisioned dashboard, and observed Linkly traces in Jaeger.
- Added a k6 redirect workload with a 95% cached / 5% miss mix and a peak target
  of 200 requests/second. In an isolated local Compose project it completed
  20,100 iterations with no dropped or interrupted iterations: 95.00% measured
  cache hits, 2.06 ms hit p95, 7.72 ms miss p95, 100% checks, and zero failed
  HTTP requests. The temporary account, database, and test link were isolated
  from the existing project stack.
- The Docker image build cannot provide its Testcontainers tests with the host
  Docker socket; its in-image Maven package step skipped those integration
  tests. The standalone Maven verification ran all 52 tests locally with Docker
  available, including the integration suites.
- Added repeatable instructions and measured results to README; detailed
  evidence is in `backend/test-evidence/M8-verification.md`.

### M9 — Deployment on free tiers (implemented and live flow verified)

- Confirmed the existing `backend/Dockerfile` already builds with JDK 21, runs
  from a JRE image as a non-root user, and applies the 512 MB JVM flags.
- Added the design's Hikari settings, Tomcat thread limit, `info` actuator
  exposure, and Upstash Redis password/TLS environment configuration.
- Extended the GitHub workflow to run backend verification on pushes and pull
  requests. A successful push to `main` builds and pushes a commit-SHA image to
  GHCR, then calls the Render deploy hook with that exact image reference.
- Chose the GHCR image-backed Render service, with Vercel for the frontend, as
  approved by the user. Updated design and README deployment steps accordingly.
- Verification passed: all 52 backend tests with 0 failures, errors, or skips;
  JaCoCo gates; `docker compose config --quiet`; production Docker image build
  and inspection; and `git diff --check`. Evidence is in
  `backend/test-evidence/M9-verification.md`.
- GitHub Actions run 7, attempt 2, passed after the Render deploy-hook secret
  was configured. The backend is live on Render and its health endpoint reports
  UP. The user confirmed the deployed Vercel frontend can create and open a
  short link end to end after aligning the CORS origin.
- The initial browser console showed a harmless favicon 404 and a CORS preflight
  rejection. The CORS issue was resolved; the favicon response does not affect
  app behavior. No hosted credentials or secrets were requested or stored.

### M10 — README and polish (implemented; Vercel routing awaiting deploy)

- Added the live frontend/backend URLs, feature list, Mermaid architecture and
  ER diagrams, ADR summary, setup and test commands, measured k6 results,
  screenshots, and known limitations to README.
- Captured public sign-in and registration pages without account or personal
  data under `docs/screenshots/`.
- A direct visit to the deployed `/register` route returned Vercel 404 even
  though in-app navigation worked. Added `frontend/vercel.json` to rewrite SPA
  routes to `index.html`; a new Vercel deployment is needed before confirming
  direct-route behavior on the live site.
- Frontend validation passed: all 19 Vitest tests, the production build, Vercel
  rewrite JSON validation, and `git diff --check`.

## Local setup reminders

- Copy `.env.example` to `.env`; configure `POSTGRES_PASSWORD` to match the
  existing local database volume. Changing it in `.env` does not change an
  initialized PostgreSQL role password.
- Generate a private `JWT_SECRET` of at least 32 bytes. Keep all local secret
  values private; generate a separate `IP_HASH_SALT` of at least 32 bytes and
  keep it stable. Do not put secret values in this file or paste them into chat.
- Keep `ID_SCRAMBLE_KEY` stable. It must be a positive odd integer not divisible
  by 31. Do not copy a public/example key into deployment.
- Check `docker compose ps` before assuming the backend is running. The last M3
  isolated validation backend has been removed.
- Testcontainers 1.21.4 connected during the latest M6 full verification.
  Confirm the test summary shows zero skipped tests; do not treat `BUILD SUCCESS`
  alone as proof that integration tests executed.

## Current working tree

- M0–M9 implementation is committed and pushed. M9 live-verification notes
  and M10 README, screenshot, and Vercel routing updates are uncommitted; retain
  these changes.
- M9 is live and verified. M10 is complete locally; confirm Vercel direct-route
  behavior after the frontend redeploy.

# Linkly

Linkly is a URL shortener with per-user link management and click analytics.

**Live:** [Frontend](https://url-shortener-pi-lilac.vercel.app) ·
[Backend health](https://linkly-api-066k.onrender.com/actuator/health) ·
[Swagger UI](https://linkly-api-066k.onrender.com/swagger-ui.html)

The backend and database may sleep on their free tiers. The first request after
idle can take about a minute.

## Features

- Register and sign in with JWT access tokens and rotating refresh tokens.
- Create generated short links or unique custom aliases; set expiry and manage
  links with owner-scoped list, search, update, and soft-delete operations.
- Redirect with HTTP 302 using Caffeine L1, Redis L2, and PostgreSQL fallback.
- View per-link daily clicks, referrers, browser, and device analytics.
- Protect registration (60/hour per IP), login (10 per 15 minutes per
  IP/email), and link creation (20/hour per user) with token-bucket rate limits;
  throttled requests return 429 with `Retry-After`.
- Use a responsive React dashboard with loading, empty, and error states.
- Inspect health, Prometheus metrics, request IDs, and distributed traces.

## Screenshots

The public authentication pages are shown below; no account or personal data is
included.

![Linkly sign-in page](docs/screenshots/login.png)

![Linkly registration page](docs/screenshots/register.png)

## Architecture

```mermaid
flowchart LR
  visitor[Visitor browser] -->|GET /{code}| api[Spring Boot API]
  user[User browser] --> frontend[React app on Vercel]
  frontend -->|REST + JWT| api
  api --> l1[(Caffeine L1)]
  l1 -->|miss| l2[(Redis L2)]
  l2 -->|miss| db[(PostgreSQL)]
  api -->|enqueue click| queue[[Bounded in-memory queue]]
  queue --> writer[Batch writer]
  writer --> db
  db --> rollup[Scheduled analytics rollup]
  rollup --> db
  actions[GitHub Actions] -->|build and publish| ghcr[GHCR]
  ghcr -->|deploy hook| render[Render backend]
```

### Entity relationship diagram

```mermaid
erDiagram
  USERS ||--o{ LINKS : owns
  USERS ||--o{ REFRESH_TOKENS : has
  LINKS ||--o{ CLICK_EVENTS : receives
  LINKS ||--o{ LINK_DAILY_STATS : aggregates
  LINKS ||--o{ LINK_DAILY_REFERRER_STATS : groups
  LINKS ||--o{ LINK_DAILY_BROWSER_STATS : groups
  LINKS ||--o{ LINK_DAILY_DEVICE_STATS : groups
```

`CLICK_EVENTS` contains only a salted IP hash, never a clear-text IP address.
Daily analytics dimensions are rolled up separately so raw click events can be
removed after their retention period.

## Local development

Requirements: Docker Compose, Java 21, Maven, and Node.js.

1. Copy `.env.example` to `.env`, set a local `POSTGRES_PASSWORD`, and generate
   private values for `JWT_SECRET` and `IP_HASH_SALT` with at least 32 random
   bytes each. For example, in PowerShell, run this once for each value:

   ```powershell
   $bytes = New-Object byte[] 32
   [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
   [Convert]::ToBase64String($bytes)
   ```

   Put the generated values in `JWT_SECRET` and `IP_HASH_SALT`; keep the IP salt
   stable to preserve consistent privacy-protected analytics. Keep
   `ID_SCRAMBLE_KEY` stable across restarts; when link ID generation is used, it
   must be a positive odd integer not divisible by 31. Do not use example values
   as production secrets.
   `LINKLY_PUBLIC_HOST` defaults to `localhost`; set it to the deployed short-link
   hostname before accepting links in production.
2. Start the backend and its dependencies:

   ```sh
   docker compose up --build
   ```

3. Check backend health at <http://localhost:8080/actuator/health>, redirect cache
   counters and latency at <http://localhost:8080/actuator/prometheus>, and
   interactive API documentation at <http://localhost:8080/swagger-ui.html>.
4. Start the frontend separately:

   ```sh
   cd frontend
   npm install
   npm run dev
   ```

The frontend reads `VITE_API_BASE_URL` from its environment. Do not commit `.env`
files or place production credentials in the repository.

## Authentication session

The access token remains in memory and expires after 15 minutes. The rotating
refresh token is stored in `sessionStorage`, allowing the app to restore the
session after a page reload in the same tab. It is cleared on sign-out or when
the server rejects it; it does not persist after the tab session ends.
`sessionStorage` is readable by JavaScript, so an XSS vulnerability could expose
the refresh token. The backend stores only a hash of each refresh token.

## Observability and performance testing

The backend adds `X-Request-ID` to each response and includes request, trace,
and span IDs in log lines. Server errors are logged with their request ID.
Prometheus and Grafana, plus a local Jaeger trace viewer, run only in the
`observability` Compose profile and bind to localhost:

```powershell
$env:TRACING_SAMPLING_PROBABILITY = '1.0'
docker compose --profile observability up --build -d
Remove-Item Env:\TRACING_SAMPLING_PROBABILITY
```

Open Prometheus at <http://localhost:9090>, Grafana at
<http://localhost:3000>, and Jaeger at <http://localhost:16686>. Grafana is a
local read-only dashboard. Tracing is sampled at 0% in the regular stack to
avoid exporting spans when the local collector is not running.

Run backend tests and enforce coverage from `backend`:

```powershell
mvn -B -ntp clean verify
```

The JaCoCo report is written to `backend/target/site/jacoco/index.html`.
`verify` enforces at least 70% line coverage overall and 100% line coverage for
ID generation and URL validation.

Run frontend tests, lint, and the production build from `frontend`:

```powershell
npm ci
npm test
npm run lint
npm run build
```

For a local redirect load test, start the Compose stack and use a dedicated
local Linkly account. The script creates and warms one link, runs a 95% cached
redirect / 5% cache-miss mix ramping to 200 requests per second, then soft-deletes
the test link. It prints the measured cache-hit ratio; k6 reports hit/miss p95
latencies and fails the run if the configured targets are missed. Do not use
this script against a hosted service.

```powershell
$env:K6_EMAIL = Read-Host 'Local load-test account email'
$securePassword = Read-Host 'Local load-test account password' -AsSecureString
$credential = New-Object System.Management.Automation.PSCredential('k6', $securePassword)
$env:K6_PASSWORD = $credential.GetNetworkCredential().Password
docker compose --profile loadtest run --rm k6 run /scripts/redirect.js
Remove-Item Env:\K6_EMAIL, Env:\K6_PASSWORD
```

An isolated local Compose run completed 20,100 redirect iterations at the
configured peak rate of 200 requests/second, with no dropped or interrupted
iterations. The measured cache-hit ratio was 95.00%; hit p95 was 2.06 ms and
miss p95 was 7.72 ms. All 20,103 checks passed and no HTTP requests failed.
These are local development measurements, not production capacity guarantees.

## Free-tier deployment (M9)

The backend image uses a JDK build stage and a non-root JRE runtime, with JVM
flags sized for a 512 MB container. The application uses a small Hikari pool for
a database that may suspend and supports Upstash Redis password authentication
and TLS. `/actuator/health` is the Render health-check path.

Before creating provider accounts, re-check current free-tier limits, card
requirements, and terms on each provider's own pricing page. Do not rely on old
quotas from comparison articles. In particular, check Neon, Upstash, Render,
GitHub Actions/GHCR, and Vercel Hobby's current usage restrictions. Keep a
keep-alive monitor off unless its usage fits the current Render allowance.

### Provider setup

1. **Neon:** create PostgreSQL in a region near Render. Use the pooled endpoint
   as `SPRING_DATASOURCE_URL` with `sslmode=require`; configure
   `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` separately.
2. **Upstash:** create Redis near Render, enable TLS, and set
   `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT`,
   `SPRING_DATA_REDIS_PASSWORD`, and `SPRING_DATA_REDIS_SSL_ENABLED=true`.
3. **Render:** create an image-backed Web Service for
   `ghcr.io/<owner>/linkly-backend:<commit-sha>`, select the eligible free plan,
   and set the health-check path to `/actuator/health`. Configure the Neon,
   Upstash, and application variables in the Render dashboard:
   `JWT_SECRET`, `IP_HASH_SALT`, `ID_SCRAMBLE_KEY`, `CORS_ALLOWED_ORIGIN`, and
   `LINKLY_PUBLIC_HOST` as well as the database and Redis variables. Keep
   `ID_SCRAMBLE_KEY` stable. If the GHCR package is private, configure a
   read-only registry credential in Render.
4. **GitHub Actions:** add the Render deploy-hook URL as the repository secret
   `RENDER_DEPLOY_HOOK_URL`. The `main` branch workflow verifies the backend,
   publishes a commit-SHA image to GHCR, then triggers Render to deploy that
   exact image. The hook URL is a secret; never put it in this repository.
5. **Vercel Hobby:** import the repository, set the project root to `frontend`,
   build command to `npm run build`, output directory to `dist`, and
   `VITE_API_BASE_URL` to the Render service origin. Set Render's
   `CORS_ALLOWED_ORIGIN` to `https://url-shortener-pi-lilac.vercel.app`, then
   redeploy. The `frontend/vercel.json` rewrite sends SPA routes such as
   `/register` to the app entry point, including on direct visits and reloads.

Finally, register from the live frontend, create a short link, and open it to
confirm the redirect reaches the backend. The first request may take a minute
while the free backend or database wakes. Do not test load limits against the
hosted free services; keep k6 runs local.

## Backend package structure

Backend code is grouped by feature first, then by responsibility:

```text
com.linkly
├── auth
│   ├── controller   HTTP endpoints
│   ├── dto          request and response data
│   ├── entity       JPA database models
│   ├── exception    auth errors and ProblemDetail mapping
│   ├── jwt          access-token creation and validation
│   ├── repository   database access
│   ├── security     authenticated principal
│   ├── service      registration, login, refresh, logout
│   └── util         refresh-token hashing
├── analytics
│   ├── controller   owner-scoped click statistics endpoint
│   ├── dto          analytics response data
│   ├── entity       queued click and browser/device values
│   ├── repository   daily rollup queries
│   └── service      async capture, batch writer, rollups, and stats
├── common
│   ├── observability request ID filter and log correlation
│   └── security     shared Spring Security configuration and handlers
├── link
│   ├── controller   link HTTP endpoints
│   ├── dto          create, update, and response data
│   ├── entity       Link JPA model
│   ├── exception    link errors and ProblemDetail mapping
│   ├── repository   owner-scoped database access
│   ├── service      create, list, update, and delete use cases
│   ├── validation   URL and alias checks
│   └── idgen        short-code generation
├── ratelimit
│   ├── config       configurable token-bucket policies and bounded bucket cache
│   ├── filter       endpoint filtering and RFC 7807 429 responses
│   └── service      per-identity rate-limit decisions and rejection metrics
└── redirect
    ├── cache        Caffeine cache entries and configuration
    ├── controller   public short-link redirects
    └── service      Caffeine -> Redis -> PostgreSQL lookup and event capture
```

`controller` handles HTTP, `service` contains use-case logic, `repository` reads and
writes the database, `entity` maps database tables, and `dto` defines API payloads.

## Key design decisions

- **Short codes (ADR-01):** a database sequence is multiplied by a stable,
  coprime key modulo `62^7` and encoded in Base62. This avoids generated-code
  collisions while making sequential IDs less obvious.
- **Redirect cache (ADR-02):** Caffeine L1 reduces Redis usage; Redis L2 and
  PostgreSQL are fallbacks. Redirects use 302 so they remain changeable and
  countable.
- **Rate limiting (ADR-03):** token buckets protect account and link-creation
  endpoints, but not redirects.
- **Click analytics (ADR-04):** a bounded in-process queue and batch inserts
  keep analytics work off the redirect response path; Kafka is not required.
- **Persistence (ADR-05):** PostgreSQL is hosted separately from the backend
  because the selected free backend host does not provide suitable persistent
  free Postgres.
- **Code organization (ADR-06):** the backend is grouped by feature, then by
  responsibility.

## Known limitations

- Free-tier backend and database cold starts can make the first request slow.
- Rate-limit buckets are in memory and are not shared across multiple backend
  instances; the current deployment is designed for one instance.
- Click events waiting in the bounded in-memory queue can be lost if the
  process crashes. Analytics are eventually consistent and may lag by up to
  10 seconds; events are dropped and counted if the queue fills.
- The frontend stores the rotating refresh token in `sessionStorage`. This
  supports restoring a session in the same tab but is readable by JavaScript,
  so an XSS vulnerability could expose it.
- The k6 figures below are from an isolated local environment, not a production
  capacity guarantee. Load tests must not be run against free hosted services.
- Free-tier quotas, eligibility, and terms can change; verify provider pricing
  before relying on them.

## Project documentation

Architecture, requirements, and design decisions are documented in
[`design.md`](design.md) and [`requirement.md`](requirement.md). Interactive API
documentation is available at the live [Swagger UI](https://linkly-api-066k.onrender.com/swagger-ui.html).

# Linkly

Linkly is a URL shortener with per-user link management and click analytics.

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
   `CORS_ALLOWED_ORIGIN` to the exact Vercel production origin, then redeploy.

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

## Rate limits

The backend applies in-memory token-bucket limits to registration (60 requests
per hour per IP), login (10 requests per 15 minutes per IP and normalized
email), and link creation (20 requests per hour per user). Redirects are not
rate-limited. Rejections return an RFC 7807 response with status 429 and a
`Retry-After` header. The limits are configurable under `linkly.rate-limit` in
`application.yml`; the in-memory buckets are intended for a single backend
instance.

## Project documentation

Architecture, requirements, and design decisions are documented in
[`design.md`](design.md) and [`requirement.md`](requirement.md). API documentation,
deployment instructions, and project screenshots will be added as those features
are implemented.

# Linkly: Design

Read `requirement.md` first. This document explains **how** it gets built and **why** each choice was made. Every ADR here is something an interviewer can ask about.

---

## 1. Tech stack (all free)

| Layer | Choice | Notes |
|-------|--------|-------|
| Language / runtime | Java 21 (LTS) | Temurin JDK |
| Backend framework | Spring Boot 3.x | Web, Validation, Data JPA, Security, Actuator |
| Database | PostgreSQL 16 | Flyway migrations |
| Cache (L1) | Caffeine (in-process) | Open source, no network call |
| Cache (L2) + shared counters | Redis | Spring Data Redis; Lettuce client |
| Rate limiting | Bucket4j | Open source token bucket; Redis-backed for shared state |
| Auth | Spring Security 6 + JWT | Stateless access token, rotated refresh token |
| API docs | springdoc-openapi | Swagger UI at `/swagger-ui.html` |
| Metrics | Micrometer + Actuator | Prometheus format |
| Tests | JUnit 5, Mockito, Testcontainers (Postgres, Redis), JaCoCo | |
| Load test | k6 | Run locally |
| Frontend | React + Vite + TypeScript | React Router, TanStack Query, Tailwind CSS, Recharts |
| CI | GitHub Actions | Free for public repos (check current limits) |
| Container | Docker, multi-stage build | Image published to GitHub Container Registry |

---

## 2. Architecture

```mermaid
flowchart LR
  V[Visitor browser] -->|GET /abc1234| API
  U[User browser] --> FE[React app - static host]
  FE -->|REST + JWT| API[Spring Boot API - Docker]
  API --> L1[(Caffeine L1)]
  API --> L2[(Redis L2)]
  API --> PG[(PostgreSQL)]
  API -->|enqueue click| Q[[Bounded in-memory queue]]
  Q -->|batch insert every 5s| PG
  PG --> R[Daily rollup job]
  GH[GitHub Actions] -->|build, test, image| REG[Container registry]
  REG -->|deploy hook| API
```

**Package layout (backend)** (package by feature, not by layer):

```
com.linkly
 ├─ auth        (controller, service, jwt, refresh-token repo)
 ├─ link        (controller, service, repo, idgen, validation)
 ├─ redirect    (controller, cache lookup service)
 ├─ analytics   (click queue, batch writer, rollup job, stats controller)
 ├─ ratelimit   (filter, bucket config)
 ├─ common      (error handling, config, utilities)
```

---

## 3. Data model (PostgreSQL)

```mermaid
erDiagram
  USERS ||--o{ LINKS : owns
  USERS ||--o{ REFRESH_TOKENS : has
  LINKS ||--o{ CLICK_EVENTS : receives
  LINKS ||--o{ LINK_DAILY_STATS : aggregates
```

```sql
CREATE TABLE users (
  id            BIGSERIAL PRIMARY KEY,
  email         VARCHAR(255) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  role          VARCHAR(10)  NOT NULL DEFAULT 'USER',
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE SEQUENCE link_id_seq;                 -- feeds the short-code generator

CREATE TABLE links (
  id          BIGINT PRIMARY KEY DEFAULT nextval('link_id_seq'),
  code        VARCHAR(30)   NOT NULL UNIQUE, -- generated code or custom alias
  long_url    VARCHAR(2048) NOT NULL,
  user_id     BIGINT        NOT NULL REFERENCES users(id),
  enabled     BOOLEAN       NOT NULL DEFAULT true,
  deleted_at  TIMESTAMPTZ,
  expires_at  TIMESTAMPTZ,
  click_count BIGINT        NOT NULL DEFAULT 0,   -- updated by the rollup job
  created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_links_user_created ON links (user_id, created_at DESC);

CREATE TABLE click_events (
  id         BIGSERIAL PRIMARY KEY,
  link_id    BIGINT      NOT NULL REFERENCES links(id),
  clicked_at TIMESTAMPTZ NOT NULL,
  ip_hash    CHAR(64)    NOT NULL,   -- SHA-256(ip + secret salt)
  referrer   VARCHAR(255),
  browser    VARCHAR(40),
  device     VARCHAR(20)
);
CREATE INDEX idx_clicks_link_time ON click_events (link_id, clicked_at);

CREATE TABLE link_daily_stats (
  link_id BIGINT NOT NULL REFERENCES links(id),
  day     DATE   NOT NULL,
  clicks  BIGINT NOT NULL,
  PRIMARY KEY (link_id, day)
);

CREATE TABLE refresh_tokens (
  id         BIGSERIAL PRIMARY KEY,
  user_id    BIGINT      NOT NULL REFERENCES users(id),
  token_hash CHAR(64)    NOT NULL UNIQUE,
  expires_at TIMESTAMPTZ NOT NULL,
  revoked    BOOLEAN     NOT NULL DEFAULT false
);
```

**Storage budget:** free Postgres tiers are small (about 0.5 to 1 GB; check the provider). `click_events` is the table that grows. Keep raw events for 30 days only (scheduled cleanup after the daily rollup), and keep `link_daily_stats` forever.

---

## 4. Short code generation (the interview centrepiece)

**Options I compared**

| Option | Pros | Cons |
|--------|------|------|
| Random 7-char code, retry on collision | Simple, unguessable | Extra DB round trip on collision; collision rate grows with data |
| Hash of the URL (e.g. first 7 chars of SHA-256) | Same URL gives same code | Collisions need handling; same URL can't have two codes |
| **DB sequence to Base62** | No collisions, one cheap call, easy to reason about | Codes are sequential and guessable unless scrambled |
| Distributed ID (Snowflake) | Works across many nodes | Overkill for one instance; codes get long |

**Decision (ADR-01):** sequence to scramble to Base62.

1. `n = nextval('link_id_seq')`
2. `scrambled = (n * K) mod 62^7`, where `K` is a large odd constant **not divisible by 31** (62 = 2 x 31, so `K` is coprime to 62^7 and the mapping is a bijection: no two inputs give the same output).
3. Encode `scrambled` in Base62 (`0-9A-Za-z`), left-pad to 7 characters.

Result: 62^7 is about 3.5 trillion codes, zero collisions, and consecutive links do not produce consecutive-looking codes. Store `K` in config, never in the code of a public repo example.

**Custom aliases** share the same `code` column and unique index. The generated alphabet and aliases can collide, so the insert relies on the unique constraint: catch `DataIntegrityViolationException` and return `409`.

**Reserved words:** a static set (`api`, `login`, `register`, `admin`, `health`, `swagger-ui`, `actuator`, ...) rejected as aliases.

---

## 5. Redirect path and caching (ADR-02)

```
GET /{code}
  1. L1 Caffeine   (max 10,000 entries, TTL 60 s)      -> hit: redirect
  2. L2 Redis      (TTL 1 h, key "link:{code}")        -> hit: fill L1, redirect
  3. PostgreSQL    (SELECT by code)                    -> fill L2 + L1, redirect
  4. Not found     -> cache a "missing" marker for 30 s (negative cache), return 404
```

- **Cached value:** `{longUrl, expiresAt, enabled}` (not the whole entity).
- **Expiry check** happens after the cache read, comparing `expiresAt` with now, so an expired link is never served from cache.
- **Invalidation:** on update/delete, evict L1 and L2 for that code. Other instances catch up when L1's 60 s TTL ends (acceptable, see FR-23).
- **Why 302 and not 301?** A 301 is cached by browsers permanently, so repeat clicks never reach the server and cannot be counted, and the destination could not be changed later.
- **Why L1 + L2?** Redis on a free plan has a monthly command limit (about 500K at the time of writing). L1 absorbs repeated hits, so Redis is only touched on L1 misses.
- **Cache stampede:** use `Caffeine.get(key, loader)` so concurrent misses for one code trigger a single load.

Metrics to expose: `cache.hit{level=l1|l2}`, `cache.miss`, `redirect.latency`.

---

## 6. Click analytics (ADR-04: async, no Kafka)

```
Redirect thread:  enqueue(ClickEvent)  -> returns immediately
Writer thread:    drain up to 500 events or every 5 s -> JDBC batch insert
Rollup job (@Scheduled, nightly or every 10 min):
                  upsert link_daily_stats, update links.click_count,
                  delete click_events older than 30 days
```

- Queue: `ArrayBlockingQueue` (capacity 10,000). If full, **drop the event and increment `clicks.dropped`**. A redirect must never wait on analytics.
- **Trade-off I must be able to explain:** events in the queue are lost if the process crashes (at most about 5 s of data). That is acceptable for analytics. If exact counts mattered, I would use a transactional outbox to Kafka. I know this from my order-system project.
- **Why not Kafka here?** I could not find a reliable free hosted Kafka. Kafka stays optional in `docker-compose` (profile `kafka`) for local experiments only. This keeps the deployed system fully free.
- **Privacy:** `ip_hash = SHA-256(ip + secretSalt)`. Never log or store raw IPs.
- Browser/device parsed from the `User-Agent` with an open-source parser library.

---

## 7. Security design

- **Passwords:** BCrypt (cost 10-12).
- **JWT:** HS256, secret from the environment (at least 32 random bytes), access token 15 min, claims `sub` (user id), `role`.
- **Refresh tokens:** random 256-bit value; only its SHA-256 is stored. **Rotation:** every refresh issues a new token and revokes the old one; reusing a revoked token revokes all of that user's tokens (theft detection).
- **Ownership:** every link query includes `user_id`; wrong owner returns `404`.
- **URL validation:** parse with `java.net.URI`; scheme must be http/https; resolve and reject loopback, link-local and private ranges; reject Linkly's own host.
- **CORS:** only the frontend origin from config.
- **Headers:** `X-Content-Type-Options`, `Referrer-Policy`, no stack traces in responses.
- **Errors:** RFC 7807 `ProblemDetail` for every error.
- **Secrets:** environment variables only; `.env.example` in Git, never `.env`.

---

## 8. Rate limiting (ADR-03)

- **Algorithm:** token bucket (Bucket4j). Allows short bursts, refills steadily.
- **Where:** a servlet filter in front of `POST /api/links`, `POST /auth/login`, `POST /auth/register`.
- **Not on `GET /{code}`:** limiting redirects would burn the Redis quota and hurt real visitors.
- **State:** in-memory for a single instance; switch the Bucket4j backend to Redis when running more than one instance. Document this limit in the README.
- **Response:** `429` with `Retry-After`.

---

## 9. REST API summary

| Method | Path | Auth | Purpose | Success |
|--------|------|------|---------|---------|
| POST | `/auth/register` | none | Create account | 201 |
| POST | `/auth/login` | none | Tokens | 200 |
| POST | `/auth/refresh` | refresh token | Rotate tokens | 200 |
| POST | `/auth/logout` | refresh token | Revoke | 204 |
| POST | `/api/links` | JWT | Create link | 201 |
| GET | `/api/links?page&size&sort&q` | JWT | My links | 200 |
| GET | `/api/links/{code}` | JWT | Details | 200 |
| PATCH | `/api/links/{code}` | JWT | Update URL/expiry/enabled | 200 |
| DELETE | `/api/links/{code}` | JWT | Soft delete | 204 |
| GET | `/api/links/{code}/stats?from&to` | JWT | Clicks per day, referrers, devices | 200 |
| GET | `/{code}` | none | Redirect | 302 / 404 / 410 |
| GET | `/actuator/health` | none | Health | 200 |

Error codes: 400 validation, 401 unauthenticated, 404 not found or not yours, 409 duplicate alias, 410 expired/deleted, 429 rate limited.

---

## 10. Frontend design

- **Pages:** Login, Register, Dashboard, Create link (modal), Link details (line chart + referrer table), 404.
- **State:** TanStack Query for server data; the access token stays in memory and the rotating refresh token is stored in `sessionStorage` to restore the session after a page reload in the same tab. This is JavaScript-readable and therefore exposed to XSS; an `HttpOnly` cookie would reduce that risk but requires cross-origin cookie support. The refresh token is cleared on sign-out or server rejection and does not persist after the tab session ends.
- **UX for free hosting:** if the first API call takes over 3 seconds, show "Waking up the server, this can take up to a minute" instead of an error.
- **Config:** `VITE_API_BASE_URL` environment variable.

---

## 11. Free-tier configuration (important!)

**Backend JVM flags (512 MB container):**
`-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError`

**Spring settings:**
```yaml
spring:
  jpa.open-in-view: false
  datasource.hikari:
    maximum-pool-size: 5
    minimum-idle: 0
    connection-timeout: 30000     # allow the free DB time to wake
    max-lifetime: 240000
server.tomcat.threads.max: 50
management.endpoints.web.exposure.include: health,info,prometheus
```

**Dockerfile:** multi-stage build; build with a JDK image, run on a JRE image, run as a non-root user.

**Cold start expectations:** a sleeping free web service needs about a minute to wake, plus JVM start-up. The first database query after idle is also slower on a suspending database. Design the UI and health checks around that.

---

## 12. Deployment on free tiers

> Free tiers change often. The table below was checked in **November 2026** against provider pages and a Sep-Oct 2026 comparison article from a hosting vendor (so treat it as a starting point). **Open each pricing page before you sign up.**

### Recommended setup (no credit card needed for these)

| Part | Service | URL | Free tier notes |
|------|---------|-----|-----------------|
| Frontend (static) | **Vercel Hobby** or **Cloudflare Pages** or **Netlify** | vercel.com, pages.cloudflare.com, netlify.com | No sleep. Vercel Hobby is non-commercial use only. Cloudflare Pages has unlimited bandwidth. Netlify uses a monthly credit system. |
| Backend (Docker) | **Render Web Service** | render.com | 750 instance-hours a month, 512 MB RAM, 0.1 CPU, sleeps after 15 min idle, about a minute to wake. Do **not** use Render's free Postgres (it expires after 30 days). |
| PostgreSQL | **Neon** | neon.com | Free plan with no card; about 0.5 to 1 GB per project (check the current figure); compute suspends when idle; limited compute hours per month. |
| PostgreSQL (alternative) | **Supabase** | supabase.com | 500 MB, no card; project pauses after about a week of inactivity and must be restored by hand. |
| Redis | **Upstash** | upstash.com | About 500K commands a month and 256 MB; one free database; archived if unused for 30 days. Watch the command count. |
| CI/CD | **GitHub Actions** + **GHCR** | github.com | Free for public repositories (check current limits). |
| Keep-alive (optional) | An uptime monitor such as **UptimeRobot** | uptimerobot.com | Pinging `/actuator/health` every few minutes avoids sleep, but one always-awake service uses about 744 of Render's 750 hours, so only run **one** free service. Check the monitor's current free terms. |

### Other backend hosts and what to know

| Service | Card needed? | Notes (as of Sep-Oct 2026 sources) |
|---------|--------------|-------------------------------------|
| **SnapDeploy** (snapdeploy.dev) | No | Free tier: 4 containers, 100 container-hours a month, 512 MB, sleeps after 15 min; no persistent disk. |
| **Railway** (railway.com) | No for trial and Free plan | One-time $5 trial credit for 30 days, then $1 a month of credit; 1 project, 3 services, no custom domain. Likely too small for a JVM after the trial. |
| **Koyeb** (koyeb.com) | **Yes**, a $29 hold | One free web service, 512 MB, sleeps after an hour. Needs a card. |
| **Google Cloud Run** (cloud.google.com/run) | **Yes** (billing account) | Generous always-free allowance, scales to zero. Costs money if you go over. |
| **Oracle Cloud Always Free** | **Yes** (card and phone) | Real always-on Arm VM, but capacity is often unavailable and the allowance was reduced in June 2026. You manage the server yourself. |
| Fly.io, Heroku | Yes | **No free tier** for new users. Skip. |

### Deployment steps (Render + Neon + Upstash + Vercel)

1. **Neon:** create a project, copy the **pooled** connection string. Add as `SPRING_DATASOURCE_URL`, `..._USERNAME`, `..._PASSWORD` (convert it to a JDBC URL).
2. **Upstash:** create a Redis database, copy host, port and password, and enable TLS. Add `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT`, `SPRING_DATA_REDIS_PASSWORD`, and `SPRING_DATA_REDIS_SSL_ENABLED=true`.
3. **GitHub Actions + GHCR:** after backend verification succeeds on `main`, build the backend image from `backend/`, publish an immutable commit-SHA tag to GHCR, and call the Render deploy hook with that image reference. Keep `RENDER_DEPLOY_HOOK_URL` in GitHub Actions secrets.
4. **Render:** create an image-backed Web Service using the GHCR image. Set the current free plan only after checking its terms. Configure DB, Redis, `JWT_SECRET`, `IP_HASH_SALT`, `ID_SCRAMBLE_KEY`, `CORS_ALLOWED_ORIGIN`, and `LINKLY_PUBLIC_HOST` as service environment variables. Set health check path to `/actuator/health`. The Docker image already supplies the section 11 JVM flags; do not duplicate them in `JAVA_TOOL_OPTIONS`.
5. **Vercel (or Cloudflare Pages):** import the repo, root = `frontend`, build = `npm run build`, output = `dist`, and set `VITE_API_BASE_URL` to the Render URL.
6. Set Render's `CORS_ALLOWED_ORIGIN` to the Vercel production origin. Redeploy the frontend after setting its API URL.
7. Put both public URLs at the top of the README. Add a note: "First request may take about a minute (free tier)." Re-check each provider's current free-tier and card requirements on its own pricing page before sign-up.

---

## 13. Testing strategy

| Level | Tools | What |
|-------|-------|------|
| Unit | JUnit, Mockito | Base62 encoder, scrambler (bijection property test), URL validator, reserved words |
| Repository | `@DataJpaTest` + Testcontainers Postgres | Queries, unique constraints, Flyway migrations |
| Integration | `@SpringBootTest` + Testcontainers (Postgres, Redis) | Full flows: register/login, create, redirect hit/miss, expiry, ownership (404), rate limit (429), click recorded |
| Concurrency | Plain threads / `CountDownLatch` | 50 parallel creates with the same alias: exactly one succeeds |
| Load | k6 (local) | Redirect mix: 95% hits, 5% misses; report p95 and cache hit ratio |
| Frontend | Vitest + Testing Library | Login form, create form validation, table rendering |

**Rule:** run load tests against a local `docker compose` stack, never against the hosted free services.

---

## 14. Architecture decision records (summary)

| ADR | Decision | Reason | Revisit when |
|-----|----------|--------|--------------|
| 01 | Sequence + bijective scramble + Base62 | No collisions, unguessable-looking codes | Multiple write nodes need ID ranges per node |
| 02 | Caffeine L1 + Redis L2, 302 redirects | Protect the free Redis quota; count every click | More than one instance needs faster invalidation (use pub/sub) |
| 03 | Token bucket, not on redirects | Protects the DB without hurting visitors | Many instances: Redis-backed buckets |
| 04 | In-process queue + batch insert (no Kafka) | Fully free; redirect never blocks | Need exact counts: outbox + Kafka |
| 05 | Neon/Supabase, not Render Postgres | Render's free DB expires in 30 days | Neon limits change |
| 06 | Package by feature | Easier to find and test one feature | Codebase grows past one team |

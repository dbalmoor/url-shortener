# Linkly: Requirements

A URL shortener with per-user link management and click analytics.
Backend: Java + Spring Boot. Frontend: React. **Every tool and every hosting service must have a free tier. No paid subscriptions.**

---

## 1. Goals

| # | Goal | Why it matters for my resume / interviews |
|---|------|-------------------------------------------|
| G1 | Fast, correct redirects backed by caching | Shows cache-aside, TTLs, hit-ratio measurement |
| G2 | Safe link creation (validation, abuse limits, unique IDs) | Shows ID generation trade-offs, rate limiting, input validation |
| G3 | Secure multi-user API (JWT, ownership checks) | Shows Spring Security in real use |
| G4 | Click analytics that never slow down a redirect | Shows async processing and batching |
| G5 | React dashboard that talks to my own API | Shows full-stack delivery |
| G6 | Tested, CI-built and live on a public URL, at no cost | Shows engineering discipline and delivery |

### Non-goals (do NOT build these)
- Custom domains, payments, teams/organisations, QR codes, browser extensions.
- Hosted Kafka (no reliable free hosting; see design.md ADR-04).
- Mobile apps, OAuth social login (optional stretch only).

---

## 2. Users

| Persona | Needs |
|---------|-------|
| **Visitor** | Opens a short link and is redirected quickly. No account needed. |
| **Registered user** | Creates and manages their own links, sees click statistics. |
| **Admin** (optional) | Disables abusive links, views system stats. |

---

## 3. Functional requirements

### 3.1 Accounts and authentication
- **FR-1** Register with email + password (password min 8 chars; stored as a BCrypt hash).
- **FR-2** Log in and receive a short-lived JWT access token (15 min) and a refresh token.
- **FR-3** Refresh tokens are rotated on use; stored hashed in the database; logout revokes them.
- **FR-4** All `/api/**` endpoints except register, login, refresh and health require a valid access token.

### 3.2 Creating links
- **FR-5** A logged-in user creates a short link from a long URL.
- **FR-6** Only `http` and `https` URLs are accepted; max length 2048 chars; must be a syntactically valid URL.
- **FR-7** Reject URLs that point to localhost, private IP ranges, or Linkly's own domain (prevents abuse and redirect loops).
- **FR-8** The system generates a 7-character Base62 code by default (see design.md section 4).
- **FR-9** The user may supply a custom alias (3-30 chars, `[A-Za-z0-9_-]`); it must be unique and must not be a reserved word (`api`, `login`, `admin`, `health`, etc.). Duplicate alias returns `409 Conflict`.
- **FR-10** The user may set an optional expiry date/time (must be in the future).
- **FR-11** Creating the same long URL twice creates two separate links (no de-duplication).

### 3.3 Redirecting
- **FR-12** `GET /{code}` responds `302 Found` with a `Location` header to the long URL.
- **FR-13** Unknown code returns `404`. Expired or disabled link returns `410 Gone`.
- **FR-14** Redirect lookups go through a cache before the database (design.md section 5).
- **FR-15** Each successful redirect records a click event **without blocking the redirect**.

### 3.4 Managing links
- **FR-16** List my links: paginated (default 20), sortable by created date or click count, searchable by code or URL fragment.
- **FR-17** View one link's details.
- **FR-18** Update a link: change the destination URL, expiry, or enabled flag. (Code is immutable.)
- **FR-19** Delete a link (soft delete; the code stays reserved and returns `410`).
- **FR-20** A user can only see or change their own links. Another user's link returns `404`, not `403`.

### 3.5 Analytics
- **FR-21** Per link: total clicks, clicks per day for a chosen range (max 90 days), top referrers, device/browser split.
- **FR-22** Visitor IP addresses are never stored in clear text (store a salted hash only).
- **FR-23** Analytics may lag by up to 10 seconds (eventual consistency is acceptable).

### 3.6 Frontend (React)
- **FR-24** Pages: Register, Login, Dashboard (links table), Create-link form, Link details (stats chart), 404.
- **FR-25** Form validation mirrors the API rules; API errors are shown as readable messages.
- **FR-26** Works on a phone-sized screen. Loading and empty states exist on every page.

### 3.7 Abuse protection
- **FR-27** Rate limit link creation: 20 per hour per user; 60 per hour per IP for anonymous endpoints.
- **FR-28** Rate limit login attempts: 10 per 15 minutes per IP + email combination.
- **FR-29** Rate limited requests return `429` with a `Retry-After` header.

---

## 4. Non-functional requirements

| ID | Requirement | Target |
|----|-------------|--------|
| NFR-1 | Redirect latency (cache hit), measured locally with k6 | p95 under 30 ms at 200 req/s |
| NFR-2 | Redirect latency (cache miss) | p95 under 120 ms locally |
| NFR-3 | Cache hit ratio after warm-up in a load test | Above 90% |
| NFR-4 | Click-recording overhead on the redirect path | Under 1 ms (enqueue only) |
| NFR-5 | Test coverage (JaCoCo, backend) | At least 70% lines; 100% on ID generation and URL validation |
| NFR-6 | Availability on the free tier | Cold starts are accepted; the app must recover without manual action |
| NFR-7 | Security | No secrets in Git; passwords hashed; JWT secret from env; CORS limited to the frontend origin |
| NFR-8 | Observability | Health endpoints, Prometheus metrics, request ID in every log line |
| NFR-9 | Reproducibility | `docker compose up` starts the full stack locally with one command |
| NFR-10 | Documentation | README with architecture diagram, setup, API docs (OpenAPI), and live URL |

---

## 5. Constraints (the "free only" rule)

1. **No paid plans, no paid trials.** If a service asks for a credit card, pick another unless it is free forever and you are comfortable with the card hold.
2. Open-source tooling only: Java 21, Spring Boot 3.x, PostgreSQL, Redis, React, Vite, Docker, k6, Testcontainers, GitHub Actions.
3. Free hosting tiers shrink and sleep. The design must work with: **512 MB RAM, cold starts, a database that suspends when idle, and about 500K Redis commands a month.** (See design.md section 9.)
4. Free tier details change. Re-check each provider's pricing page before relying on it.

---

## 6. Out of scope for v1 (stretch ideas)
- Link preview/unfurl, bulk import, API keys, QR codes, geo analytics (needs a GeoIP database), Google sign-in, hosted Kafka.

---

## 7. Acceptance criteria (definition of done)

- [ ] All FR items above are implemented or explicitly marked out of scope in the README.
- [ ] `docker compose up` runs backend, Postgres, Redis and frontend locally.
- [ ] Integration tests (Testcontainers) cover: register/login, create link, redirect (hit and miss), expiry, ownership, rate limit, click recording.
- [ ] GitHub Actions builds, tests and builds the Docker image on every push.
- [ ] A k6 script exists in `/load-test`, and the README shows **measured** p95 and cache hit ratio.
- [ ] Backend and frontend are deployed on free tiers and the live URLs are in the README.
- [ ] README has: architecture diagram, ER diagram, decisions list, setup steps, screenshots, known limitations.
- [ ] I can explain every ADR in design.md in two minutes without notes.

---

## 8. Resume bullets this project should earn (fill in real numbers only)

> Built a URL shortener in Spring Boot with Redis cache-aside redirects ([p95] ms at [N] req/s, [X]% cache hit ratio in k6), JWT auth, token-bucket rate limiting and asynchronous click analytics; Testcontainers-tested, GitHub Actions CI, React dashboard, deployed on free tiers.

---

## 9. Risks

| Risk | Mitigation |
|------|------------|
| Free backend sleeps after idle; first request is slow | Accept for demo; show a "waking up" state in the UI; optional uptime pinger |
| Free Redis command quota (about 500K/month) runs out | Local in-memory cache first (L1); no Redis calls on cache hits; load-test locally, never against hosted Redis |
| Free Postgres suspends when idle; first query is slow | Small connection pool, longer connection timeout, retry on first connect |
| Scope creep | Build in the order of the plan; skip stretch items until v1 is deployed |

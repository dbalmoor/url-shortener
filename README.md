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

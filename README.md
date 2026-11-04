# Linkly

Linkly is a URL shortener with per-user link management and click analytics.

## Local development

Requirements: Docker Compose, Java 21, Maven, and Node.js.

1. Copy `.env.example` to `.env`, set a local `POSTGRES_PASSWORD`, and generate a
   private JWT secret with at least 32 random bytes. For example, in PowerShell:

   ```powershell
   [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
   ```

   Put the generated value in `JWT_SECRET`. Keep `ID_SCRAMBLE_KEY` stable across
   restarts; when link ID generation is used, it must be a positive odd integer not
   divisible by 31. Do not use the example values as production secrets.
2. Start the backend and its dependencies:

   ```sh
   docker compose up --build
   ```

3. Check backend health at <http://localhost:8080/actuator/health>. Interactive API
   documentation is at <http://localhost:8080/swagger-ui.html>.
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
├── common
│   └── security     shared Spring Security configuration and handlers
└── link
    ├── Link.java          link database model
    ├── LinkRepository.java link database access
    └── idgen              short-code generation
```

`controller` handles HTTP, `service` contains use-case logic, `repository` reads and
writes the database, `entity` maps database tables, and `dto` defines API payloads.

## Project documentation

Architecture, requirements, and design decisions are documented in
[`design.md`](design.md) and [`requirement.md`](requirement.md). API documentation,
deployment instructions, and project screenshots will be added as those features
are implemented.

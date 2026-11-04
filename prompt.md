# Linkly: Prompts for my AI coding assistant

How to use this file: paste **Section 1** once at the start of a session (Claude Code, Copilot Chat, or any assistant that can read the repo). Then paste **one milestone prompt** from Section 3 at a time. Put `requirement.md` and `design.md` in the repo root first so the assistant can read them.

**My rule:** the assistant writes boilerplate, config and tests. **I write the core logic myself** (marked ✍ below), then ask the assistant to review it. I must be able to explain every line before it is committed.

---

## 1. Master prompt (paste first)

```
You are my pair-programming mentor on a project called Linkly, a URL shortener with
click analytics. Read requirement.md and design.md in the repo root completely before
answering. Treat them as the source of truth. If you want to deviate, tell me why and
wait for my approval.

PROJECT RULES
- Backend: Java 21, Spring Boot 3.x, Maven, PostgreSQL, Redis, Flyway, Caffeine,
  Bucket4j, Spring Security 6 with JWT, springdoc-openapi, Micrometer.
- Frontend: React + Vite + TypeScript, TanStack Query, Tailwind, Recharts.
- Every dependency and every hosting service must have a free tier. Do not add paid
  services, paid SDKs or anything that needs a credit card. If unsure, ask me.
- Never put secrets in code, tests, Docker files or Git history. Use environment
  variables and a .env.example.
- Package by feature (see design.md section 2). Constructor injection only.
- Use Flyway for all schema changes. Never use hibernate ddl-auto=update.
- Return errors as RFC 7807 ProblemDetail. No stack traces in responses.
- Write tests with the code: JUnit 5, Mockito, Testcontainers for Postgres and Redis.
- Keep changes small: one feature per commit, conventional commit messages
  (feat:, fix:, test:, docs:, chore:).

HOW WE WORK
1. We work on ONE milestone at a time. Do not start the next until I say "next".
2. Before writing code, give me a plan in at most 8 bullets: files to create/change,
   the approach, and any trade-off. Wait for my "go".
3. Mark parts as ✍ when I must write them myself. For those, give me only: the method
   signature, the contract, edge cases to handle, and the tests that must pass. Do NOT
   write the implementation unless I ask.
4. When I paste my own implementation, review it like an interviewer: correctness,
   edge cases, complexity, naming, thread-safety, and what you would ask me about it.
5. After each milestone, list: what was done, how I verify it (exact commands), and
   2 questions an interviewer could ask me about it.
6. If a requirement is ambiguous, ask one question at a time instead of guessing.
7. Keep explanations short and concrete. No long theory.

Reply "ready" and summarize in 5 bullets what you understood about the project.
```

---

## 2. Reusable prompts

**Review my code (interviewer mode)**
```
Review the code I just wrote as a senior backend interviewer. Give me: (1) bugs or
edge cases I missed, (2) time/space complexity and thread-safety, (3) Spring or Java
mistakes, (4) naming/structure issues, (5) three follow-up questions you would ask me.
Do not rewrite it. Point to line numbers and let me fix it.
```

**I'm stuck (hint ladder)**
```
I'm stuck on <problem>. Give me a hint ladder: first a one-line nudge, and wait.
Only if I say "more", give a bigger hint. Only if I say "show", give the solution.
```

**Explain what you generated**
```
Explain the code you generated in <file> as if I must defend it in an interview:
what each class does, why this approach over the alternative, and what breaks if
I remove or change <part>.
```

**Debug**
```
Here is the error / failing test: <paste>. Here is the relevant code: <paste>.
First tell me the most likely cause and how to confirm it with one experiment.
Do not change code until I confirm.
```

**Interview drill (after each milestone)**
```
Interview me on what we just built. Ask one question at a time, wait for my answer,
then grade it (correct / partial / wrong) and tell me what a stronger answer includes.
Cover design decisions, trade-offs, failure cases and complexity. 8 questions.
```

---

## 3. Milestone prompts (one at a time)

### M0: Repo and local environment
```
Milestone M0. Create the repo skeleton: backend (Spring Boot, Maven), frontend
(Vite React TS), docker-compose.yml (Postgres 16, Redis 7, and the backend), .env.example,
.gitignore, README skeleton, GitHub Actions workflow that runs `mvn verify` on push.
Add Flyway and an empty first migration. Add Actuator health. Give me the plan first.
Done when: `docker compose up` starts everything and /actuator/health returns UP.
```

### M1: Data model and ID generation
```
Milestone M1. Create Flyway migrations for the tables in design.md section 3 and the
JPA entities and repositories (users, links). 
✍ I will write: the Base62 encoder and the scrambler `(n * K) mod 62^7` (ADR-01).
For the ✍ part give me only: class and method signatures, the contract, edge cases,
and the tests that must pass. Include a property-style test that proves the mapping is
a bijection on a sample range, and a test that codes are always 7 characters.
Done when: migrations apply on Testcontainers Postgres and my ID tests pass.
```

### M2: Authentication
```
Milestone M2. Implement register, login, refresh (with rotation and reuse detection) and
logout per design.md section 7. Use Spring Security 6 stateless config, BCrypt, JWT
HS256 with the secret from an environment variable, refresh tokens stored as SHA-256
hashes. ✍ I will write the refresh-token rotation logic (the reuse-detection part).
Add integration tests: wrong password, expired token, reused refresh token revokes all
tokens of that user. Done when: all auth tests pass and Swagger UI shows the endpoints.
```

### M3: Create and manage links
```
Milestone M3. Implement the link endpoints in design.md section 9: create (generated code
and custom alias), list (pagination, sort, search), get, update, soft delete. Validate
URLs per FR-6/FR-7. ✍ I will write the URL validator (scheme check, private/loopback
IP rejection, own-host rejection) and the reserved-alias check. Ownership rule: another
user's link returns 404. Tests: duplicate alias returns 409, 50 parallel creates with the
same alias yield exactly one success, ownership checks.
Done when: all tests pass and I can create and list links from Swagger UI.
```

### M4: Redirect with two-level cache
```
Milestone M4. Implement GET /{code} per design.md section 5: Caffeine L1, Redis L2,
database fallback, negative cache, expiry and disabled checks, 302/404/410, cache
eviction on update/delete. ✍ I will write the cache lookup service itself (the lookup
order and fill logic). Expose Micrometer counters for l1 hit, l2 hit, miss. Tests with
Testcontainers: hit, miss, expired link, deleted link, eviction after update.
Done when: metrics show L1/L2/miss counts and tests pass.
```

### M5: Click analytics
```
Milestone M5. Implement the click pipeline in design.md section 6: bounded
ArrayBlockingQueue, a writer thread doing batch inserts (500 events or 5 s), drop-on-full
with a `clicks.dropped` counter, daily rollup job, 30-day cleanup, and
GET /api/links/{code}/stats. Hash IPs with a salt, never store raw IPs.
✍ I will write the batch writer's drain loop and the rollup SQL.
Tests: events are persisted in batches, queue-full drops without blocking, rollup is
idempotent (running twice does not double count). Done when: clicking a link updates stats
within 10 seconds.
```

### M6: Rate limiting
```
Milestone M6. Add Bucket4j rate limits per design.md section 8 (link creation, login,
register; not redirects). Return 429 with Retry-After. ✍ I will write the key
resolution (user id vs IP) and the bucket configuration. Tests: limit reached returns 429,
a different user is unaffected, bucket refills after the window.
Done when: tests pass and metrics count rejected requests.
```

### M7: Frontend
```
Milestone M7. Build the React pages in design.md section 10: Login, Register, Dashboard
(table with pagination, sort, search), Create-link modal, Link details with a Recharts
line chart and referrer table, 404. Use TanStack Query, a typed API client, and handle
loading, empty and error states. Add a "waking up the server" message when the first API
call takes more than 3 seconds. ✍ I will write the API client's token refresh handling.
Done when: I can register, create a link, open it and see its stats chart.
```

### M8: Quality, load test, observability
```
Milestone M8. Add JaCoCo with a 70% line threshold, a k6 script in /load-test (95% cache
hits, 5% misses, ramp to 200 req/s), a local Prometheus + Grafana in a docker-compose
profile, and request-ID logging (MDC). Run the load test locally and help me read the
results. Done when: README can show measured p95 latency and cache hit ratio.
```

### M9: Deploy on free tiers
```
Milestone M9. Prepare deployment per design.md sections 11-12: multi-stage Dockerfile
(non-root, JRE image), JVM flags for 512 MB, Hikari settings for a database that
suspends, CORS config from env, health check path, and a GitHub Actions job that builds
and pushes the image and calls a deploy hook. Give me a step-by-step checklist for
Neon + Upstash + Render + Vercel (or Cloudflare Pages). Remind me to re-check each
provider's current free-tier limits on its own pricing page. Do not store any secret in
the repo. Done when: the live frontend creates and opens a short link end to end.
```

### M10: README and polish
```
Milestone M10. Write the README: live URLs, architecture diagram (mermaid), ER diagram,
feature list, decisions (ADR summary), how to run locally, how to run tests, load-test
results with real numbers, screenshots, known limitations (cold starts, in-memory rate
limit, lost events on crash). Then interview me on the whole project (8 questions).
```

---

## 4. Checklist before every commit

- [ ] I can explain every changed line.
- [ ] Tests pass locally (`mvn verify`).
- [ ] No secrets, no `.env`, no personal data in the diff.
- [ ] Commit message follows `type: short description`.
- [ ] Notes added to my DSA/Java notes if I learned something new.

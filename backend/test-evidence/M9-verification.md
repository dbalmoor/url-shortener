# M9 repository verification evidence

## Backend tests and coverage

From `backend`, run:

```powershell
mvn -B -ntp clean verify
```

Result: 52 tests, 0 failures, 0 errors, and 0 skipped. The JaCoCo coverage
checks passed. This environment ran Maven with JDK 25; the project still
compiles for Java 21.

## Deployment configuration

From the repository root:

```powershell
docker compose config --quiet
git diff --check
docker build --tag linkly-backend:m9-verification --file backend\Dockerfile backend
docker image inspect linkly-backend:m9-verification --format 'user={{.Config.User}} entrypoint={{json .Config.Entrypoint}}'
docker image rm linkly-backend:m9-verification
```

All commands passed. The built image runs as `appuser` and contains the expected
512 MB JVM flags. Compose configuration and whitespace validation passed.

The Docker image build's Maven `package` phase cannot access the host Docker
socket, so Docker-backed Testcontainers cases are skipped inside that build.
The standalone Maven verification above ran all 52 tests with Docker available.

## Hosted validation

GitHub Actions run 7, attempt 2, completed successfully after the
`RENDER_DEPLOY_HOOK_URL` repository secret was configured. Backend verification,
GHCR image publication, and the Render deploy-hook step passed.

The user confirmed that Render's `/actuator/health` returned `UP` and that the
deployed Vercel frontend successfully registered/logged in, created a short
link, and opened it through the redirect flow. An initial CORS preflight error
was resolved by aligning `CORS_ALLOWED_ORIGIN` with the frontend origin. The
browser's favicon 404 was non-blocking.

Manual end-to-end validation was reported by the user; no secrets or connection
strings were included in this evidence. The Vercel deployment-specific hostname
may change; use the stable production domain for `CORS_ALLOWED_ORIGIN`.

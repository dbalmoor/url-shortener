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

## Pending hosted validation

The GitHub Actions publish/deploy workflow was not triggered during this
verification. Live validation still requires provider setup and secrets entered
directly into the Neon, Upstash, Render, Vercel, and GitHub dashboards. No
secrets belong in this repository or in this evidence file.

# Linkly

Linkly is a URL shortener with per-user link management and click analytics.

## Local development

Requirements: Docker Compose, Java 21, Maven, and Node.js.

1. Copy `.env.example` to `.env` and set a local `POSTGRES_PASSWORD`.
   Keep `ID_SCRAMBLE_KEY` stable across restarts; it must be a positive odd integer
   not divisible by 31.
2. Start the backend and its dependencies:

   ```sh
   docker compose up --build
   ```

3. Check backend health at <http://localhost:8080/actuator/health>.
4. Start the frontend separately:

   ```sh
   cd frontend
   npm install
   npm run dev
   ```

The frontend reads `VITE_API_BASE_URL` from its environment. Do not commit `.env`
files or place production credentials in the repository.

## Project documentation

Architecture, requirements, and design decisions are documented in
[`design.md`](design.md) and [`requirement.md`](requirement.md). API documentation,
deployment instructions, and project screenshots will be added as those features
are implemented.

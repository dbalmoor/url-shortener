# M7 frontend verification

## Automated validation

The standalone validation plan completed with all four assertions passing:

| Assertion | Result |
| --- | --- |
| `npm run build` | Passed |
| `npm run lint` | Passed |
| `npm run test:evidence` | 15 passed, 0 failed, 0 skipped across 5 files |
| Vite `/register` route | HTTP 200 |

The test command writes the JUnit report to [m7-vitest.xml](./m7-vitest.xml).
The complete validator output is [standalone-result.json](../.tsupgrader/runtime-validation/standalone-result.json),
using the repeatable plan at [eval-plan.json](../.tsupgrader/runtime-validation/eval-plan.json).
That standalone result predates the session-persistence follow-up below.

## Session-persistence follow-up

The access token stays in memory. The rotating refresh token is stored in
`sessionStorage` and exchanged on app startup so a reload in the same tab
restores the session. Invalid refresh tokens are cleared; temporary API failures
preserve the stored token and show a retryable error.

Latest frontend verification after this change: 19 tests passed across 6 files.
The tests cover reload restoration, refresh-token rotation, invalid tokens, and
temporary API failure handling. The JUnit report above contains this latest run.

After fixing dashboard short-link URLs and adding confirmed soft deletion, the
frontend tests (15 passed), lint, and production build were rerun successfully.
Dashboard tests cover the backend-origin short-link URL, delete cancellation,
successful deletion/list refresh, and API error handling.

Commands to rerun from `frontend`:

```powershell
npm ci
npm run build
npm run lint
npm run test:evidence
```

The runtime-validation HTTP probe starts Vite and checks
`http://localhost:5173/register`. Its result is included in
`standalone-result.json`.

## Live Compose checks

The backend health check returned `{"status":"UP"}`; see
[m7-backend-health.log](./m7-backend-health.log). A live API smoke flow returned
HTTP 201 for registration and link creation, 200 for login, link details, and
analytics, and 302 for redirect. Its output is in
[m7-api-smoke.log](./m7-api-smoke.log). The PowerShell wrapper exited nonzero
after those assertions because its output-redirection syntax was misplaced;
the assertions themselves completed before that wrapper error.

## Notes

- Recharts emits a non-failing zero-dimension warning in JSDOM because test
  containers do not have browser layout dimensions; the chart rendering test
  passed.
- The Playwright recording child was unavailable, so the recorded-flow
  validation fell back to the passing `/register` HTTP probe. The abandoned
  recording request was canceled and cleaned up.
- The Docker image build could not expose the host Docker socket to Testcontainers.
  Backend health and the live API smoke flow were checked against the running
  Compose stack; backend Testcontainers coverage is not part of this frontend
  validation.

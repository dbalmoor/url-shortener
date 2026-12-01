# M7 frontend verification

## Automated validation

The standalone validation plan completed with all four assertions passing:

| Assertion | Result |
| --- | --- |
| `npm run build` | Passed |
| `npm run lint` | Passed |
| `npm run test:evidence` | 12 passed, 0 failed, 0 skipped across 5 files |
| Vite `/register` route | HTTP 200 |

The test command writes the JUnit report to [m7-vitest.xml](./m7-vitest.xml).
The complete validator output is [standalone-result.json](../.tsupgrader/runtime-validation/standalone-result.json),
using the repeatable plan at [eval-plan.json](../.tsupgrader/runtime-validation/eval-plan.json).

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

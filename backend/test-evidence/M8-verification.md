# M8 verification evidence

## Backend tests and coverage

From `backend`, run:

```powershell
mvn -B -ntp clean verify
```

Result: 52 tests, 0 failures, 0 errors, and 0 skipped. The JaCoCo verification
passed with 88.86% overall line coverage. `Base62Encoder`, `LinkIdGenerator`,
and `UrlValidator` each had 100% line coverage. The report is generated at
`backend/target/site/jacoco/index.html`.

## Runtime observability

Validated with an isolated Compose project so its database and ports did not
interfere with the existing Linkly stack:

- Backend `/actuator/health` returned `UP`.
- A supplied `X-Request-ID` was echoed in the response.
- `/actuator/prometheus` returned HTTP 200 and Prometheus reported one healthy
  scrape target.
- The Linkly dashboard was provisioned in Grafana.
- Jaeger listed the `linkly` service and returned sampled traces.
- `docker compose config --quiet` passed for the observability configuration.

## Redirect load test

The k6 run used a disposable local account and an isolated PostgreSQL volume.
The test created and warmed a link, exercised the 95% cached / 5% miss workload
at a configured peak of 200 requests/second, and soft-deleted the link during
teardown.

| Measurement | Result |
| --- | ---: |
| Completed iterations | 20,100 |
| Dropped or interrupted iterations | 0 |
| Measured cache-hit ratio | 95.00% (19,095 hits / 1,005 misses) |
| Cached redirect p95 | 2.06 ms |
| Cache-miss redirect p95 | 7.72 ms |
| k6 checks | 20,103 / 20,103 passed |
| Failed HTTP requests | 0 / 20,106 |

All configured thresholds passed. These measurements describe this local
development environment and are not production capacity guarantees. The
isolated test stack and its database volume were removed after validation.

## Environment note

The Docker image build runs Maven `package`, but its build container cannot
access the host Docker socket, so Docker-backed Testcontainers cases are skipped
there. The standalone `mvn clean verify` run above executed all 52 tests with
Docker available and reported no skipped tests.

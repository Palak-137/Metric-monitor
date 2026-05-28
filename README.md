# Deployments Service

Tiny Java HTTP service that ingests and serves deployment event data. Uses only the JDK — no Maven, Gradle, or external dependencies.

## Requirements

- Java 17 or newer (`java -version`)

## Run

From this directory:

```bash
javac -d bin src/*.java
java -cp bin App
```

The server listens on `http://localhost:8080`. Override the port with `PORT=9000 java -cp bin App` or `java -Dport=9000 -cp bin App`.

## Endpoints

### `GET /deployments`

List all deployments. Optional filters:

- `service` — exact match, case-insensitive (e.g. `billing-api`)
- `status` — exact match, case-insensitive (e.g. `success`, `failed`, `rolled_back`, `in_progress`)

```bash
curl http://localhost:8080/deployments
curl 'http://localhost:8080/deployments?service=billing-api'
curl 'http://localhost:8080/deployments?status=failed'
curl 'http://localhost:8080/deployments?service=billing-api&status=failed'
```

### `GET /deployments/:id`

Fetch a single deployment. Returns 404 if the id is not found.

```bash
curl http://localhost:8080/deployments/deploy_019
```

### `GET /metric`

Compute per-service metrics over a trailing time window.

- `services` — **required**, comma-separated list of services to report on. Empty/missing → 400.
- `time_range` — window size, format `<number><unit>` where unit is `s`, `m`, `h`, or `d`. Default `1h`. Examples: `30s`, `15m`, `1h`, `7d`.

The window is anchored to the server's current time: `[now - time_range, now]`. The handler grabs `Instant.now().getEpochSecond()` for the math and converts back to ISO when emitting `window_start` / `window_end`.

For each requested service it returns:

- `deployment_frequency` — total events in the window (any status).
- `failure_rate` — `failed / (success + failed + rolled_back)`. `in_progress` is excluded from both numerator and denominator. `0.0` if no completed events.
- `p95_duration_seconds` — nearest-rank p95 over completed events only.

A requested service with no events in the window still gets an entry, with all-zero metrics. Service matching is case-insensitive, but the response echoes the spelling from the request. Response order matches request order.

```bash
curl 'http://localhost:8080/metric?services=billing-api,auth-service'
curl 'http://localhost:8080/metric?services=billing-api&time_range=30d'
```

Response:

```json
{
  "time_range": "30d",
  "window_start": "2026-04-28T14:32:00Z",
  "window_end": "2026-05-28T14:32:00Z",
  "services": [
    { "service": "billing-api",  "deployment_frequency": 5, "failure_rate": 0.4000, "p95_duration_seconds": 320 },
    { "service": "auth-service", "deployment_frequency": 0, "failure_rate": 0.0000, "p95_duration_seconds": 0 }
  ]
}
```

**Note:** the seed data spans 2025-04-12 to 2025-05-11. With the default `1h` window you'll get an empty `services` array. Use a longer `time_range` (e.g. `?time_range=10000h`) to include the seeded events.

## Event shape

```json
{
  "id": "deploy_019",
  "service": "billing-api",
  "status": "failed",
  "duration": 320,
  "timestamp": "2025-04-28T14:32:00Z",
  "commit_sha": "abc123d"
}
```

## Project layout

```
src/
  App.java                  entry point, starts HttpServer on $PORT (default 8080)
  Deployment.java           record for a single deployment event
  DeploymentStore.java      in-memory store + 32 seeded events
  DeploymentHandler.java    HTTP handler for /deployments and /deployments/:id
  MetricsHandler.java       HTTP handler for /metric (per-service stats over a time window)
  Json.java                 small hand-rolled JSON serializer
bin/                        compiled classes (created by javac)
```

Storage is in-memory; the seed list lives in `DeploymentStore.seeded()`. Swap in a different backing list or a database by changing how `DeploymentStore` is constructed in `App.main`.

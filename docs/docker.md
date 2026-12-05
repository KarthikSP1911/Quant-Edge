# Docker

`docker-compose.yml` (repo root) supports two modes.

## Mode 1 — full local stack

```bash
docker compose --profile local up --build
```

Starts everything: `postgres`, `redis` + `redis-http` (a REST-protocol sidecar — see below),
`zookeeper` + `kafka`, `n8n` (optional price-alert notifications, see below), `neo4j` (optional
knowledge graph, see below), `ml` (optional risk forecaster, see below), `backend`, `frontend` and
`nginx`. No `.env` required; every backend env var has a Docker-friendly default (see
`backend/src/main/resources/application.properties`).

- App (via nginx): http://localhost (set `NGINX_PORT` to use another host port)
- Backend: http://localhost:8080 (health: http://localhost:8080/actuator/health)
- Frontend: http://localhost:3000
- n8n editor (only if you set `N8N_ENABLED=true`): http://localhost:5678
- Neo4j Browser (only if `NEO4J_ENABLED=true`): http://localhost:7474
- ML service (health only; `/v1` needs `X-ML-Key`): http://localhost:8001/health

## Profiles

| Profile | Services it adds                                                                        |
| ------- | --------------------------------------------------------------------------------------- |
| (none)  | `backend`, `frontend`, `nginx` — bring your own hosted infra via `.env`                 |
| `local` | `postgres`, `redis`, `redis-http`, `zookeeper`, `kafka`, `n8n`, `neo4j`, `ml`           |
| `ml`    | `ml` only, e.g. `docker compose --profile ml up -d ml` next to a backend run from Maven |

## nginx reverse proxy

`nginx` is the single entry point at http://localhost: `/api/*` and `/graphql` go to the backend,
everything else to the frontend, so the browser sees one origin. Routing, timeouts, SSE handling
and TLS notes are in [nginx.md](nginx.md). `FRONTEND_URL` defaults to `http://localhost` to match,
and the frontend image is built with an empty `NEXT_PUBLIC_API_URL`.

**Redis note**: `RedisCacheClient` always speaks Upstash's REST protocol
(`GET /get/{key}`, `POST /set/{key}`), never the native Redis wire protocol — that's how the app
talks to Redis in every environment. Locally there's no Upstash, so `redis-http`
(`hiett/serverless-redis-http`) fronts the plain `redis` container and translates REST calls to
RESP, and `UPSTASH_REDIS_REST_URL` defaults to `http://redis-http:80`.

**Kafka note**: hosted mode (Aiven) needs `SASL_SSL`; local Docker Kafka runs `PLAINTEXT`.
`spring.kafka.security.protocol` and the SASL/SSL-bundle properties are env-driven
(`KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_*`, `KAFKA_SSL_BUNDLE`, `KAFKA_SSL_TRUSTSTORE_LOCATION`) so
the same `application.properties` works against both — see `.env.example`.

**n8n note**: the `n8n` service starts under the `local` profile regardless (cheap to leave
running), but the backend only dispatches webhooks to it when `N8N_ENABLED=true` — alerts still
fire and push SSE updates either way. Bound to `127.0.0.1:5678` only. Complete the owner-account
setup and import `n8n/workflows/price-alert.json` before enabling the flag — see
`docs/n8n-setup.md`.

**Neo4j note**: off by default (`NEO4J_ENABLED=false`) — the `neo4j` service still starts under
the `local` profile either way (it's cheap to leave running), but the backend never opens a Bolt
connection to it unless the flag is `true`. Bound to `127.0.0.1:7474`/`7687` only. See README's
"Knowledge Graph" section.

**ML note**: the `ml` service (built from `ml/`) is stateless: the trained model is baked into the
image from the committed `ml/artifacts/`, and the backend sends it price bars. It starts under the
`local` and `ml` profiles, bound to `127.0.0.1:8001`, with `ML_SHARED_SECRET` defaulting to a local
placeholder. The backend only calls it when `ML_ENABLED=true`, so nothing depends on it being up.
See [ml-risk-forecaster.md](ml-risk-forecaster.md).

**Upload limits**: the attachment, voice and screenshot-import routes accept up to 12 MB through
nginx (1 MB elsewhere), matching the backend's own multipart limits (10 MB per file, 12 MB per
request, in `application.properties`).

## Mode 2 — external/hosted infra

Provide a `.env` at the repo root with hosted connection details (Neon Postgres, Upstash Redis,
Aiven Kafka — see `.env.example`), then:

```bash
docker compose up nginx backend frontend --build
```

The `postgres`/`redis`/`redis-http`/`zookeeper`/`kafka` services (and the `n8n`/`neo4j`/`ml`
add-ons) are gated behind profiles, so they don't start; `backend` reads connection details
straight from `.env`. Add `--profile ml` to run the ML service next to hosted infra.

## Health checks

`/actuator/health` aggregates: Postgres (Boot's built-in `DataSource` health check), Redis
(custom indicator pinging Upstash's/`redis-http`'s `/ping`), and Kafka (custom indicator running
`AdminClient.describeCluster()` with a 3s timeout, reusing the app's own `KafkaAdmin` config so it
picks up whichever security protocol is active). `/actuator/health/readiness` and
`/actuator/health/liveness` are exposed via Boot's health probe groups for use as Docker/K8s
readiness and liveness checks.

## Deploying to a host

Compose is for local and single-host use. For Render and other managed platforms (separate
services, no Compose) see [deploy.md](deploy.md).

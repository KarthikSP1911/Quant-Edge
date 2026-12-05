# Deploying QuantEdge

QuantEdge is two stateless containers (Spring Boot backend, Next.js frontend) plus external managed
services, and an optional third container for the ML risk forecaster (`ml/`, FastAPI). Nothing is
host-specific: any platform that runs Docker images and injects `$PORT` works (Render, Railway,
Fly.io, Cloud Run, a VPS). `render.yaml` at the repo root is a ready Render Blueprint.

## Architecture on a host

```
Browser ──► frontend (Next.js)  ── proxies /api, /graphql ──► backend (Spring Boot) ──► ml (FastAPI, optional)
   └──── SSE and Google sign-in, direct to the backend ─────────►     │
                                          Neon Postgres · Upstash Redis · Aiven Kafka · Groq · Qdrant
```

- **Only the backend talks to the ML service.** It sends the service price bars once per weekday
  and authenticates with the `X-ML-Key` shared secret (`ML_SHARED_SECRET`). The browser never
  calls it, so it needs no CORS and no public route beyond what the backend can reach.

- **Same-origin by proxy.** On split hosts (`*.onrender.com` subdomains are different sites) the
  refresh-token cookie is `SameSite=Lax`, so a browser would not send it to a different site. The
  frontend therefore proxies `/api/*` and `/graphql` to the backend (`frontend/next.config.ts`,
  driven by `BACKEND_URL`). The browser only sees the frontend origin for API calls and the cookie
  stays first-party.
- **SSE goes direct.** Order-fill and agent-trace streams authenticate with a query-string token (no
  cookie), so they connect straight to the backend via `NEXT_PUBLIC_DIRECT_BACKEND_URL` to avoid
  the proxy buffering them. The backend's CORS allow-list (`FRONTEND_URL` / `CORS_ALLOWED_ORIGINS`)
  must include the frontend origin.
- **Google sign-in goes direct too.** Spring keeps the OAuth2 login state in a server session
  cookie, so the flow must start and finish on the backend host. The sign-in button links to
  `NEXT_PUBLIC_DIRECT_BACKEND_URL`; the backend then redirects to `FRONTEND_URL/oauth2/callback`,
  and the frontend completes login through the proxied `/api/auth/oauth2/callback`.
- **Build-time values.** `NEXT_PUBLIC_*` and `BACKEND_URL` are baked into the frontend at
  `next build`. Changing them needs a redeploy.

## External services (no containers needed)

| Need                        | Service                                           | Env vars                                                                |
| --------------------------- | ------------------------------------------------- | ----------------------------------------------------------------------- |
| Postgres                    | Neon (or Render Postgres)                         | `DATABASE_URL` (JDBC form), `DATABASE_USERNAME`, `DATABASE_PASSWORD`    |
| Redis (REST)                | Upstash                                           | `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN`                    |
| Kafka                       | Aiven (SASL_SSL)                                  | `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_SASL_USERNAME`, `KAFKA_SASL_PASSWORD` |
| LLM / vectors / market data | Groq, Qdrant, Finnhub, Twelve Data, Alpha Vantage | see `.env.example`                                                      |
| Price alerts (optional)     | n8n Cloud or a self-hosted n8n instance           | `N8N_ENABLED=true`, `N8N_WEBHOOK_URL`, `N8N_WEBHOOK_SECRET`             |
| Knowledge graph (optional)  | Neo4j AuraDB Free (or any Neo4j 5.x instance)     | `NEO4J_ENABLED=true`, `NEO4J_URI`, `NEO4J_USERNAME`, `NEO4J_PASSWORD`   |
| Multimodal agents           | Groq (same key as the LLM)                        | `MULTIMODAL_ENABLED`, `GROQ_VISION_MODEL`, `GROQ_STT_MODEL`             |

Render has no managed Kafka or Upstash-style Redis, which is why those stay external. Price-alert
webhook delivery and the knowledge graph are both off by default (`N8N_ENABLED=false`,
`NEO4J_ENABLED=false`) and have no service in `render.yaml` — Render's web services use ephemeral
disks, which doesn't suit either's default persistence, so point them at n8n Cloud / an external
Neo4j instance if you enable them. See `docs/n8n-setup.md` and README's "Knowledge Graph" section.

**Postgres URL.** The backend needs the JDBC form,
`jdbc:postgresql://<host>:5432/<db>?sslmode=require`, with the user and password in their own
variables. Neon and Render Postgres both hand out a `postgresql://user:password@host/db` URL, so
split it. Flyway migrations run on backend startup.

## The ML service (optional)

The ML risk forecaster is the one add-on that is a service in `render.yaml`: `quantedge-ml`, built
from `ml/Dockerfile`, health check `/health`. It holds no data (the model ships inside the image
from the committed `ml/artifacts/`) and is called once per weekday, so the free plan is enough; the
backend's `ML_TIMEOUT_MS` is set to 90 s in the Blueprint to cover a sleeping instance waking up.

| Variable           | Where   | Value                                                                   |
| ------------------ | ------- | ----------------------------------------------------------------------- |
| `ML_SHARED_SECRET` | ml      | Generated by the Blueprint                                              |
| `ML_SHARED_SECRET` | backend | Copied from the ml service by `fromService`; nothing to set             |
| `ML_SERVICE_URL`   | backend | The ml service's URL, e.g. `https://quantedge-ml.onrender.com`          |
| `ML_ENABLED`       | backend | `false` in the Blueprint. Set `true` once `ML_SERVICE_URL` is filled in |
| `ML_RISK_CRON`     | backend | `0 30 22 * * MON-FRI` (UTC, after the US close)                         |

Leave `ML_ENABLED=false` and the backend never calls the service, so you can also delete
`quantedge-ml` from the Blueprint if you don't want it. Design and evaluation are in
[ml-risk-forecaster.md](ml-risk-forecaster.md).

## Deploy on Render

1. Push the repo to GitHub/GitLab. In Render choose **New → Blueprint** and select it; Render reads
   `render.yaml` and creates `quantedge-backend`, `quantedge-frontend` and the optional
   `quantedge-ml`.
2. Fill the `sync: false` prompts. JWT secrets are generated for you. Leave
   `FRONTEND_URL`, `BACKEND_URL` and `NEXT_PUBLIC_DIRECT_BACKEND_URL` for step 3 if you do not know the URLs
   yet (use a placeholder such as `https://placeholder.invalid`).
3. After the first deploy, copy the two public URLs and set:
   - backend `FRONTEND_URL` = `https://<frontend>.onrender.com`
   - frontend `BACKEND_URL` and `NEXT_PUBLIC_DIRECT_BACKEND_URL` = `https://<backend>.onrender.com`

   No trailing slashes. Then redeploy the frontend (the values are build-time) and the backend.

4. **Google sign-in:** in the Google Cloud console add
   `https://<backend>.onrender.com/login/oauth2/code/google` to the OAuth client's authorized
   redirect URIs (the callback lands on the backend host; the backend runs with
   `server.forward-headers-strategy=native` so it builds an `https` URI behind Render's proxy).
5. **Razorpay webhook** (optional): point it at `https://<backend>.onrender.com/api/webhooks/razorpay`
   and set `RAZORPAY_WEBHOOK_SECRET`. Without the secret the endpoint returns 503 by design.
6. **Price alerts** (optional): set `N8N_ENABLED=true`, `N8N_WEBHOOK_URL` (your n8n instance's
   imported `price-alert.json` webhook URL) and `N8N_WEBHOOK_SECRET` on the backend. See
   `docs/n8n-setup.md`.
7. **Risk forecasts** (optional): set the backend's `ML_SERVICE_URL` to the `quantedge-ml` URL
   and `ML_ENABLED=true`, then redeploy the backend. The first run happens at startup if
   `risk_forecasts` is empty; an admin can also trigger one with
   `POST /api/admin/ml/risk-forecasts/run`.

## Other hosts

- **Any Docker host:** build `backend/` and `frontend/` images, set the same env vars, and make
  sure the platform sets `PORT` (or accept the defaults, 8080 and 3000). Health check:
  `/actuator/health/liveness` (backend) and `/login` (frontend). The optional `ml/` image honours
  `$PORT` too (default 8001) and answers `/health`.
- **Custom domain with a shared parent** (`app.example.com` and `api.example.com`): the cookie is
  same-site, so you can skip the proxy. Leave `BACKEND_URL` empty, set `NEXT_PUBLIC_API_URL` to the
  API origin, and add the frontend origin to `CORS_ALLOWED_ORIGINS`.
- **Fully cross-site, no proxy:** set `COOKIE_SAMESITE=None` and `COOKIE_SECURE=true`. Browsers that
  block third-party cookies will still break login, so prefer the proxy.
- **Single VPS with Docker Compose:** use the bundled nginx single-origin proxy, see
  [nginx.md](nginx.md) and [docker.md](docker.md).

## Things to know

- **Memory.** The JVM sizes its heap to 70% of the container limit (`JAVA_OPTS`). 512MB works for
  light use; 1GB is comfortable.
- **Cold starts.** Free tiers sleep when idle. The backend's Kafka consumer and SSE streams need an
  always-on instance, so use a paid plan for the backend.
- **Exports.** PDF/CSV exports are written to `./exports` inside the container (`EXPORT_BASE_PATH`)
  and are lost on redeploy. Mount a persistent disk there if you need them to survive.
- **Secrets.** Never commit `.env`. Set secrets in the host's dashboard.

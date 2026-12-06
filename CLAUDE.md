# CLAUDE.md

## Project

**QuantEdge** — AI-powered stock research and simulated trading platform.
Tagline: "AI-powered stock research, quantified"
Building from scratch. No existing codebase to migrate or reference.

## Tech Stack

- **Backend:** Spring Boot 4.x (`backend/pom.xml` pins the parent), Java 21, Maven
- **Frontend:** Next.js 16 App Router, React 19, TypeScript, Tailwind 4, shadcn/ui (new-york, Radix primitives in `frontend/src/components/ui/`, `cn` in `@/lib/cn`), lucide-react icons, cmdk palette, next-themes light/dark, framer-motion
- **DB:** PostgreSQL 16 (Neon hosted, `postgres:16-alpine` locally) with Flyway migrations
- **Cache:** Redis 7, always spoken to over Upstash's REST protocol (`redis-http` shim locally)
- **Messaging:** Apache Kafka — Aiven (SASL_SSL) hosted; the local compose stack runs Bitnami Kafka with ZooKeeper (`local` profile)
- **GenAI:** Groq via Spring AI 2.0 (openai/gpt-oss-120b, OpenAI-compatible client)
- **Charts:** TradingView lightweight-charts
- **Testing:** JUnit 5, Mockito, Testcontainers
- **DevOps:** Docker Compose, nginx (single-origin reverse proxy, `nginx/nginx.conf`), Render Blueprint (`render.yaml`)
- **Workflow automation (optional):** n8n Community Edition, feature-flagged (`N8N_ENABLED`, default off) — delivers price-alert notifications only, see Database section below
- **Knowledge graph (optional):** Neo4j Community Edition via the plain Bolt driver, feature-flagged (`NEO4J_ENABLED`, default off) — see Database section below
- **Multimodal agents:** Groq vision (`GROQ_VISION_MODEL`, default `qwen/qwen3.8-27b`) and Whisper STT (`GROQ_STT_MODEL`) through the same Spring AI OpenAI client; Apache PDFBox for PDF text and page rendering; `MULTIMODAL_ENABLED` (default on) — see Database section below
- **ML risk forecaster (Phase 7):** Python 3.11 FastAPI service in `ml/` serving a LightGBM 5-day volatility model and the strategy backtest engine, feature-flagged (`ML_ENABLED`, default off) — see Database section below

## API Design Rules

- **REST** for writes: auth, buy/sell, place/cancel orders, export PDF/CSV, send chat, trigger agent
- **GraphQL** for reads: company list/detail, portfolio, watchlist, transactions, dashboard, orders, audit log, comparison, timeline, chat history, research notes
- **SSE** for push: order fill notifications, agent reasoning trace
- **Kafka** is internal only — the frontend never touches it
- Never add a REST read endpoint where a GraphQL query belongs, and vice versa

## Data Strategy

- **PostgreSQL** — all permanent data
- **Redis** — prices (15min TTL), charts (15–60min), news (1hr), indicators (24hr), profiles (24hr)
- Cache-first: ~90% of page loads must hit Redis/Postgres only. External APIs are called on cache miss only.
- External API rate limits are hard constraints: Finnhub 60/min, Twelve Data 800/day, Alpha Vantage 25/day, Groq 30/min

## Database — 21 tables

users, refresh_tokens, oauth_codes, companies, portfolios, orders, order_executions, watchlists, audit_logs, research_notes, alerts, notification_outbox, chat_history, pending_actions, wallet_transactions, agent_runs, agent_steps, attachments, agent_run_attachments, risk_forecasts, backtest_runs

All schema changes go through Flyway migrations. Never hand-edit a migration that has already been applied — write a new one.

`wallet_transactions` backs the Razorpay (Test Mode) wallet top-up feature (USD via Razorpay Checkout.js → virtual `users.balance` credits, at a fixed $1 = 10 credits rate; no real money is ever charged). The backend creates a Razorpay Order server-side, the frontend opens the Checkout.js modal client-side, and a JWT-authenticated verify-payment endpoint checks the HMAC-SHA256 payment signature before crediting — a `payment.captured` webhook (`X-Razorpay-Signature`-verified) backs that up idempotently in case the browser closes first. `RAZORPAY_WEBHOOK_SECRET` is optional — Test Mode only hands out a key ID and key secret up front, and getting a webhook secret requires a public HTTPS URL for Razorpay to call; without it, the webhook endpoint just refuses requests (503) instead of skipping verification, and the primary verify-payment flow still works standalone. It lives outside the 7-phase build plan below — it was added on its own `feature/stripe-wallet-topup` branch rather than a `phase-<n>/*` one, and commits use the `wallet` commitlint scope.

`agent_runs`/`agent_steps` back the research agent's plan/act/observe loop (`ResearchAgentOrchestrator`) — durable task state and short/long-term memory for each run, replacing the old in-memory-only SSE trace as the source of truth for what the agent did. See README's "AI / Agentic Architecture" section for the full design.

`alerts` backs user-set alerts (price above/below, daily % move vs previous close, RSI(14) crossing a level; `threshold` holds the price, percent or level), managed on the `/alerts` page and evaluated in-process against every `stock-prices` Kafka tick (`AlertEvaluationService`, its own consumer group — never touches order matching) with cooldown/no-double-fire enforced by an atomic DB claim, not a cache. `notification_outbox` records each fire in the same transaction and backs the optional n8n webhook delivery (`NotificationDispatcher`): HMAC-SHA256 signed, retried with backoff, gated entirely by `N8N_ENABLED` (default off) — alerts still fire, record, and push a live SSE update with the flag off; only the outbound webhook is affected. This lives outside the 7-phase build plan below — it was added on its own `feature/n8n-price-alerts` branch, and commits use the `n8n` commitlint scope; the alerts page and the move/RSI types came later on `feature/alerts-ui-and-signals` with the `alerts` scope. RSI and the time machine read daily candles through the shared, cache-first `DailyBarsService`. See README's "Price Alerts" section and `docs/n8n-setup.md`/`docs/integration-decisions.md` for the full design.

The research agent is a **supervisor with specialist agents** (the "Multimodal Research Desk"): `ResearchAgentOrchestrator` holds only handoff tools (`SupervisorDelegationTools`: Chart Vision, Document Analyst, Market Data, Verifier) plus `proposeTrade`. The specialists that read user files have no tools, and the Verifier checks perceived numbers against OHLC data fetched in code. `attachments` stores sanitized uploads (magic-byte type check, images re-encoded to PNG, PDF text via PDFBox; raw bytes purged after 7 days). `agent_run_attachments` scopes a run to at most 5 of the user's own files, and `agent_steps.agent_name` records which agent did each step. All agents in a run share one LLM-call budget (`quantedge.ai.multimodal.max-llm-calls-per-run`, default 14) to protect Groq's 30/min limit. Voice (`POST /api/v1/voice/transcribe`) is an input adapter, not an agent, and audio is never stored. Chat reaches the specialists through `ChatTools#analyzeAttachment`, and `POST /api/v1/portfolio/import-screenshot` reads broker holdings screenshots into suggestions only (never orders). It lives outside the 7-phase build plan below: it was added on its own `feature/multimodal-agents` branch, and commits use the `multimodal` commitlint scope (agent-loop changes use `agent`). See README's "Multimodal Multi-Agent Research Desk" section and `docs/integration-decisions.md` Part C.

A Neo4j knowledge graph (Company/Sector/NewsArticle/ResearchNote nodes) is an optional projection derived from Postgres and Qdrant, feature-flagged (`NEO4J_ENABLED`, default off) and never the source of truth for anything — it can be dropped and rebuilt via an admin-only backfill endpoint. Every bean that touches it is individually conditional on the flag, so disabled means no Bolt connection is ever attempted. It lives outside the 7-phase build plan below — it was added on its own `feature/neo4j-knowledge-graph` branch, and commits use the `neo4j` commitlint scope. See README's "Knowledge Graph" section and `docs/integration-decisions.md` for the full design and the decisions behind it (driver choice, server image pin, why the RAG graph-expansion flag stays off).

`risk_forecasts` backs the ML risk forecaster (Phase 7, branch `phase-7/ml-risk-forecaster`, commit scope `ml`). Every weekday after the US close, `RiskForecastJob` loads daily bars cache-first (one Twelve Data call per company + SPY), gets 5-day volatility forecasts from the stateless `ml/` FastAPI service (`X-ML-Key` shared secret), upserts one row per company/day/model version, pushes a `risk-alert` SSE event to holders when a stock's regime turns HIGH (SSE only — `notification_outbox` requires a user `alerts` row), and backfills `realized_vol` once the horizon has passed for live tracking. Every bean that calls the ML service is conditional on `ML_ENABLED` (default off); the GraphQL reads (`riskForecast`, `riskForecastHistory`, `riskRanking`, `portfolioRisk`, `modelCard`) resolve to null/empty when it's off. The model is trained offline in `ml/training/` with walk-forward validation against persistence, EWMA and HAR-RV baselines; `ml/artifacts/` (model, metrics, plots) is committed. See `docs/ml-risk-forecaster.md`.

`backtest_runs` backs the strategy backtester (`/backtest` page, branch `feature/strategy-backtester`, commit scope `backtest`). `POST /api/v1/backtests` (REST, since it saves a row) validates the strategy and window (at most 10 years), loads the stock's and SPY's daily bars through `DailyBarsService` with up to 400 warm-up bars, and sends them to the `ml/` service's `POST /v1/backtest/run` (`ml/quantedge_ml/backtest.py`: long-only SMA_CROSS, RSI_BAND, BREAKOUT, BUY_AND_HOLD; the signal at day t's close fills at t+1's open, with slippage and commission). The result JSON is stored as returned and only the newest 50 runs per user are kept; history is read through GraphQL (`backtestRuns`, `backtestRun`). The strategy spec is a discriminated union on `type` in every layer (TypeScript union, Java sealed `StrategySpec`, pydantic), and the parameter bounds must stay identical in all three. It reuses `ML_ENABLED`/`ML_*` and adds no env vars; with ML off the POST returns 503. It lives outside the 7-phase build plan. See `docs/strategy-backtester.md`.

## Branding / Design Tokens

```
Font: Inter (400, 500, 600) | Theme: light (default) + dark
Page bg        #F8FAFC
Card bg        #FFFFFF
Sidebar/hover  #F1F5F9
Border         #E2E8F0
Text primary   #0F172A
Text secondary #64748B
Text muted     #94A3B8
Accent blue    #2563EB
Accent light   #DBEAFE
Profit/up      #16A34A
Loss/down      #DC2626
Warning        #F59E0B
```

Logo: "Quant" in #0F172A + "Edge" in #2563EB. No tagline under the logo.

These are the light values of the `--color-*` variables in `frontend/src/styles/globals.css`; `.dark`
redefines them, and shadcn's token names (`background`, `primary`, `muted`, `sidebar`, ...) map
onto them. Style with the variables, never raw hex, so both themes work. lightweight-charts can't
read CSS variables, so charts take their colours from `useChartPalette()` (`src/lib/chartTheme.ts`).

## Build Phases

1. Auth + project setup (7 features)
2. Core CRUD — companies, portfolio, market orders, dashboard, GraphQL reads (13)
3. Kafka + order matching engine — limit/stop-loss/stop-limit, SSE (16)
4. Standout features — audit log + AOP, comparison, time machine, exports (18)
5. GenAI + research agent — Spring AI, 9 tools, 5-step agent, SSE trace (13). The fixed 5-step
   pipeline was later replaced by the plan/act/observe supervisor described above.
6. Testing + DevOps — 80%+ coverage, Testcontainers, Actuator (9). The JaCoCo floor in
   `backend/pom.xml` is currently 40%; 80% is still the target.
7. ML optional — FastAPI + a LightGBM 5-day volatility/risk forecaster (shipped). The original
   FinBERT and price-direction ideas were dropped; `docs/ml-risk-forecaster.md` explains why.

**Hard rule:** do not start a phase until the previous one is fully working and demo-able.

## Git Workflow — follow this strictly

- `main` is always green and demo-able. Never commit directly to `main`.
- One branch per feature: `phase-<n>/<short-kebab-description>`
  Examples: `phase-1/jwt-auth`, `phase-3/order-matcher-consumer`
- **Commit frequently** — after every logically complete unit of work, not at the end of a feature. A passing test, a new entity, a working endpoint, a migration: each is its own commit.
- Conventional commit messages: `feat:`, `fix:`, `refactor:`, `test:`, `chore:`, `docs:`
  Example: `feat(auth): add refresh token rotation`
- Never bundle unrelated changes into one commit.
- Run the build and tests before every commit. Do not commit broken code.
- When a feature is done and verified, merge to `main` and delete the branch — ask permission
  before the delete step (see Working Agreement).
- Tell me the branch name before you start work on it.

## Tooling

Repo-wide git hooks and linting are enforced via **Lefthook**, installed once at the repo
root (not per-package). See `.claude/skills/setup/SKILL.md` for first-time setup steps.

Git hooks are defined in `lefthook.yml`; commit messages are checked by `commitlint.config.js`
against `@commitlint/config-conventional`. Scopes are required and limited to the list in that
file: the original domains (`auth`, `portfolio`, `orders`, `kafka`, `graphql`, `agent`, `ui`,
`db`, `docker`), `tooling` for repo-wide/meta changes (CI config, lint rules, build scripts, docs
that span the repo) that don't belong to a single feature domain, and one scope per add-on
feature (`wallet`, `n8n`, `neo4j`, `multimodal`, `ml`, `alerts`, `backtest`). Headers are capped at 72 characters. Frontend lint/format rules are in
`frontend/eslint.config.mjs` and `frontend/.prettierrc.json`; backend formatting/style rules are
in `pom.xml` (Spotless) and `backend/checkstyle.xml`. Root-level whitespace/line-ending rules are
in `.editorconfig` and `.gitattributes`.

A `test`-scoped H2 profile (`backend/src/test/resources/application.properties`) backs the
fast `mvn test` run used by pre-push, so `mvn test` doesn't require a live Postgres instance.
Full-schema integration coverage against real Postgres still happens via Testcontainers in
Phase 6.

## Working Agreement

- Ask before installing a new dependency that isn't in the planned stack.
- Ask before deleting anything — branches (local or remote), files, database rows/tables,
  migrations, or force-pushing. This applies even after a merge is verified green.
- Never commit secrets. All keys go in `.env`, which is gitignored. Keep `.env.example` updated.
- Prefer editing existing files over creating new ones.
- When something in this file becomes stale, update CLAUDE.md as part of the same commit.

## Deployment

- Two deploy shapes, both in `docs/`: nginx single origin for one host (`docs/nginx.md`), and split
  services on Render or similar (`docs/deploy.md`, `render.yaml`). Keep them working together.
- The refresh cookie is `SameSite=Lax`, so the browser must reach the API on the frontend's site:
  nginx, or Next.js rewrites when `BACKEND_URL` is set. SSE and Google OAuth2 are the exceptions and
  go straight to the backend (`NEXT_PUBLIC_DIRECT_BACKEND_URL`).
- `NEXT_PUBLIC_*` and `BACKEND_URL` are baked into the frontend at build time; a change needs a
  rebuild.
- A new env var must be added to `.env.example`, `docker-compose.yml` (backend service) and
  `render.yaml` in the same commit. Commit scope for this work is `docker`.
- The optional `ml/` service is a third Render web service (`quantedge-ml`, free plan) and a
  `ml`/`local` compose profile. The backend reaches it at `ML_SERVICE_URL` with the `X-ML-Key`
  shared secret.

## Documentation

- `docs/README.md` indexes every doc in the repo. `README.md` is the overview; each add-on feature
  has its own section there plus a doc in `docs/`.
- When behaviour, endpoints, env vars or tables change, update `README.md`, the matching `docs/`
  file and `docs/api-contract.md` (endpoint catalogue) in the same commit.
- `wiki/` is an interview study kit with hard-coded repo counts (tables, migrations, endpoints).
  Refresh its numbers when those change.

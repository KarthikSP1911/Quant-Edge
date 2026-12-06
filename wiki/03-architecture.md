# 03 – Architecture

> Prev: [02-technology-stack.md](02-technology-stack.md) · Next: [05-non-technical-explanation.md](05-non-technical-explanation.md) (reading order) · Deep dive: [04-technical-explanation.md](04-technical-explanation.md)

## 1. How the pieces talk to each other (plain words)

- **Browser ⇄ Next.js frontend** – the UI. It never talks to Kafka, Postgres or Qdrant.
- **Frontend ⇄ Spring Boot backend** – three channels, chosen on purpose (rule in [CLAUDE.md](../CLAUDE.md)):
  - **REST** (`/api/...`) for **writes** – login, buy/sell, place/cancel order, chat, wallet, exports.
  - **GraphQL** (`/graphql`) for **reads** – dashboard, portfolio, orders, company detail, etc.
  - **SSE** (`/api/orders/stream`, `/api/v1/agent/trace/{id}`) for **server push** – fill notifications, price/risk alerts and the agent's live reasoning.
- **Backend ⇄ PostgreSQL** – all permanent data (JPA + Flyway).
- **Backend ⇄ Redis (Upstash REST)** – cache-first for market data; cache failure = cache miss, never an error (`RedisCacheClient`).
- **Backend ⇄ Kafka** – _internal only_: price events → matching engine → trade events → SSE.
- **Backend ⇄ Groq / Qdrant / Finnhub / Twelve Data / Alpha Vantage / Razorpay** – external services. Groq serves three models: text, vision and Whisper speech-to-text.
- **Optional add-ons, each behind a flag and off by default:** **n8n** (the backend POSTs a signed webhook when a price alert fires), **Neo4j** (a graph projection rebuildable from Postgres), and the **Python ML service** (the backend sends it price bars once per weekday and stores the risk forecasts it returns, and sends it bars on demand to run a strategy backtest). Nothing in the core app depends on them being up.
- **nginx** (one-host deploy) puts frontend and backend behind a single origin so the refresh cookie is first-party.

It is a **modular monolith**: one Spring Boot process; "Market Data / Orders / AI / Wallet / Matcher" are packages, not microservices (the README diagram caption says the same).

## 2. High-level architecture

```mermaid
flowchart TB
    U[User browser]
    subgraph Edge
      NGX[nginx single origin]
    end
    subgraph FE[Next.js frontend :3000]
      UI[Pages + React Query hooks]
    end
    subgraph BE[Spring Boot backend :8080]
      SEC[JwtAuthFilter + SecurityConfig]
      REST[REST controllers - writes]
      GQL[GraphQL resolvers - reads]
      SSE[SSE emitters]
      SVC[Services: Order, Matcher, Wallet, Chat, Agent, Export]
      SCH[Schedulers: PriceSync, NewsSync, OrderExpiry, AttachmentPurge, RiskForecast]
      KP[Kafka producers]
      KC[Kafka consumers]
    end
    PG[(PostgreSQL)]
    RD[(Redis / Upstash)]
    KF[(Kafka: stock-prices, executed-trades)]
    QD[(Qdrant)]
    EXT[Finnhub / Twelve Data / Alpha Vantage]
    LLM[Groq LLM]
    RZP[Razorpay]
    ML[ML service - FastAPI, optional]
    N4J[(Neo4j - optional)]
    N8N[n8n - optional]

    U --> NGX
    NGX -->|/| UI
    NGX -->|/api, /graphql| SEC
    SEC --> REST
    SEC --> GQL
    SEC --> SSE
    REST --> SVC
    GQL --> SVC
    SVC --> PG
    SVC --> RD
    SVC --> QD
    SVC --> LLM
    SVC --> RZP
    SCH --> EXT
    SCH --> RD
    SCH --> KP --> KF --> KC --> SVC
    KC --> SSE
    SCH -.-> ML
    SVC -.-> N4J
    SVC -.-> N8N
```

## 3. Request flow – "place a limit order" (REST → DB → Kafka → SSE)

Matches the code in `OrderService.placeOrder`, `PriceSyncScheduler`, `OrderMatcherConsumer`, `OrderMatcherService`, `TradeExecutionService`, `TradeExecutedProducer`, `TradeExecutedConsumer`, `OrderSseRegistry`.

```mermaid
sequenceDiagram
    actor User
    participant UI as Next.js (OrderTicket + usePlaceOrder)
    participant API as OrderController
    participant OS as OrderService
    participant DB as PostgreSQL
    participant SCH as PriceSyncScheduler (every 15 min)
    participant K1 as Kafka stock-prices
    participant MC as OrderMatcherConsumer
    participant MS as OrderMatcherService
    participant TE as TradeExecutionService
    participant K2 as Kafka executed-trades
    participant TC as TradeExecutedConsumer
    participant SSE as OrderSseRegistry
    User->>UI: Place LIMIT BUY
    UI->>API: POST /api/orders (Bearer JWT)
    API->>OS: placeOrder(user, request)
    OS->>DB: INSERT order status=OPEN (idempotency_key UUID)
    OS-->>UI: 200 PlacedOrderResponse
    Note over SCH,K1: runs independently
    SCH->>SCH: Finnhub quote -> Redis PriceCache
    SCH->>K1: PriceEventMessage(symbol, price)
    K1->>MC: onPriceEvent
    MC->>MS: matchSymbol(symbol, price)
    MS->>DB: find OPEN orders for company
    MS->>MS: group by user, virtual threads per user
    MS->>DB: SELECT ... FOR UPDATE order (PESSIMISTIC_WRITE)
    MS->>TE: fillExistingOrder if trigger met
    TE->>DB: update balance + portfolio + order=FILLED + order_execution (one tx)
    TE-->>K2: publishAfterCommit(TradeExecutedMessage)
    MC->>K1: ack.acknowledge()
    K2->>TC: onTradeExecuted
    TC->>SSE: sendToUser(userId, "order-fill")
    SSE-->>UI: SSE event -> toast
```

## 4. Auth flow (JWT access + rotating httpOnly refresh cookie)

Code: `AuthController`, `AuthService`, `JwtService`, `JwtAuthFilter`, `RefreshTokenService`, frontend `lib/api/client.ts`, `lib/auth/refresh.ts`.

```mermaid
sequenceDiagram
    actor User
    participant FE as Next.js
    participant AC as AuthController
    participant AS as AuthService
    participant RT as RefreshTokenService
    participant F as JwtAuthFilter
    User->>FE: email + password
    FE->>AC: POST /api/auth/login
    AC->>AS: login() (rate limiter -> AuthenticationManager -> BCrypt)
    AS->>RT: store SHA-256 hash of refresh token
    AC-->>FE: body {accessToken}; Set-Cookie refreshToken (httpOnly, path=/api/auth)
    FE->>FE: save accessToken in localStorage
    FE->>F: any API call, Authorization: Bearer access
    F->>F: verify JWT, load User from DB, set SecurityContext
    Note over FE,F: 15 minutes later: access token expired
    FE->>F: API call -> 401
    FE->>AC: POST /api/auth/refresh (cookie sent automatically)
    AC->>RT: consume(): mark old token revoked
    alt token already revoked (reuse)
        RT->>RT: revoke ALL tokens for user -> 401
    else valid
        AC-->>FE: new access token + new refresh cookie
        FE->>F: retry original request once
    end
```

Google login: Spring `oauth2Login` → `OAuth2SuccessHandler` creates/links user → redirects to `/oauth2/callback?code=<one-time code>` → frontend `POST /api/auth/oauth2/callback` exchanges the code for tokens (so tokens never appear in a URL).

## 5. AI flow – chat can _propose_, only the user can _confirm_

```mermaid
sequenceDiagram
    actor User
    participant UI as Chat UI
    participant CS as ChatService
    participant LLM as Groq
    participant CT as ChatTools
    participant PS as PendingOrderService
    participant DB as pending_actions
    participant PC as PendingOrderController
    User->>UI: "Buy 10 AAPL"
    UI->>CS: POST /api/v1/chat
    CS->>LLM: messages + tools
    LLM-->>CS: tool_call placeOrder(...)
    CS->>CT: placeOrder -> stage only
    CT->>PS: stage(userId, request)
    PS->>DB: INSERT PENDING (partial unique index: 1 per user)
    UI->>User: shows PendingOrderCard
    User->>UI: clicks Accept
    UI->>PC: POST /api/v1/chat/pending-order/confirm
    PC->>PS: confirm(user) -> OrderService.buy/placeOrder
```

## 6. ER diagram (21 tables)

From the JPA entities in `backend/.../entity/` and migrations V1–V28.

```mermaid
erDiagram
    USERS ||--o{ ORDERS : places
    USERS ||--o{ PORTFOLIOS : holds
    USERS ||--o{ WATCHLISTS : tracks
    USERS ||--o{ AUDIT_LOGS : generates
    USERS ||--o{ CHAT_HISTORY : writes
    USERS ||--o{ RESEARCH_NOTES : owns
    USERS ||--o{ WALLET_TRANSACTIONS : tops_up
    USERS ||--o{ AGENT_RUNS : starts
    USERS ||--o{ PENDING_ACTIONS : proposes
    USERS ||--o{ REFRESH_TOKENS : has
    COMPANIES ||--o{ ORDERS : traded
    COMPANIES ||--o{ PORTFOLIOS : held
    COMPANIES ||--o{ WATCHLISTS : listed
    COMPANIES ||--o{ RESEARCH_NOTES : about
    COMPANIES ||--o{ AGENT_RUNS : researched
    ORDERS ||--o{ ORDER_EXECUTIONS : filled_by
    AGENT_RUNS ||--o{ AGENT_STEPS : logs
    AGENT_RUNS ||--o| PENDING_ACTIONS : may_raise
    USERS ||--o{ ATTACHMENTS : uploads
    AGENT_RUNS ||--o{ AGENT_RUN_ATTACHMENTS : uses
    ATTACHMENTS ||--o{ AGENT_RUN_ATTACHMENTS : linked_in
    USERS ||--o{ ALERTS : sets
    COMPANIES ||--o{ ALERTS : watched_by
    ALERTS ||--o{ NOTIFICATION_OUTBOX : queues
    COMPANIES ||--o{ RISK_FORECASTS : forecast_for
    USERS ||--o{ BACKTEST_RUNS : runs
    USERS {
      uuid id PK
      string email UK
      decimal balance "default 10000.00"
      enum role
      enum auth_provider
      bool email_verified
    }
    ORDERS {
      uuid id PK
      enum side
      enum type "MARKET LIMIT STOP_LOSS STOP_LIMIT"
      int quantity
      enum status "PENDING OPEN FILLED CANCELLED REJECTED EXPIRED"
      decimal limit_price
      decimal stop_price
      uuid idempotency_key UK
    }
    PORTFOLIOS { uuid id PK
      int quantity
      decimal average_cost }
    ORDER_EXECUTIONS { uuid id PK
      decimal execution_price
      int executed_quantity }
    PENDING_ACTIONS { uuid id PK
      string request_json
      enum status "PENDING CONFIRMED REJECTED EXPIRED" }
    REFRESH_TOKENS { uuid id PK
      string token_hash UK
      bool revoked }
    WALLET_TRANSACTIONS { uuid id PK
      string razorpay_order_id UK
      decimal credits_awarded
      enum status }
    ATTACHMENTS { uuid id PK
      enum kind "CHART_IMAGE DOCUMENT PORTFOLIO_SCREENSHOT"
      string sha256
      bytes content "purged after 7 days"
      string extracted_text }
    ALERTS { uuid id PK
      string condition_type "PRICE_* PCT_CHANGE_* RSI_CROSS_*"
      decimal threshold
      int cooldown_seconds
      timestamp last_fired_at }
    NOTIFICATION_OUTBOX { uuid id PK
      string payload_json
      string status "PENDING SENT FAILED DEAD"
      int attempt_count }
    RISK_FORECASTS { uuid id PK
      date as_of
      double predicted_vol
      string regime "LOW NORMAL HIGH"
      jsonb drivers
      string model_version
      double realized_vol "backfilled" }
    BACKTEST_RUNS { uuid id PK
      string symbol
      string strategy_type
      jsonb strategy_json
      jsonb params_json
      jsonb result_json }
```

`oauth_codes` (one-time Google login codes) has no FK to users. `agent_steps` also gained an `agent_name` column (V26) recording which agent did each step.
Unique constraints: `portfolios(user_id, company_id)`, `watchlists(user_id, company_id)`, `orders.idempotency_key`, `companies.symbol`, partial unique index `pending_actions(user_id) WHERE status='PENDING'`, `risk_forecasts(company_id, as_of, model_version)`.

Tables by feature: core trading and auth (V1–V11), Phase 4 audit log (V12), AI (V13–V15, V19–V21), wallet (V17–V18), price alerts (V22–V23), multimodal (V24–V26), ML (V27), strategy backtester (V28).

## 7. Deployment shapes

| Shape                | How                                                                                                                                                                             | Files                                                         |
| -------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------- |
| One host             | `docker compose --profile local up --build` → nginx on :80                                                                                                                      | `docker-compose.yml`, `nginx/nginx.conf`, `docs/nginx.md`     |
| Split hosts (Render) | 2 services (+ optional `quantedge-ml`); Next.js rewrites `/api` + `/graphql` to the backend; SSE and Google login go straight to the backend (`NEXT_PUBLIC_DIRECT_BACKEND_URL`) | `render.yaml`, `docs/deploy.md`, `frontend/src/lib/config.ts` |

## 8. Annotated folder structure

```
Quant Edge/
├── CLAUDE.md                  project rules (API design, git workflow, data strategy)
├── README.md                  public overview with diagrams
├── docker-compose.yml         local stack (profile "local" = Postgres, Redis, Kafka...)
├── render.yaml                Render Blueprint (hosted deploy)
├── lefthook.yml               git hooks (lint, format, tests, commitlint)
├── nginx/nginx.conf           single-origin proxy (SSE-aware)
├── docs/                      index (README), api-contract, deploy, docker, nginx, n8n, integration decisions, ML, backtester
├── wiki/                      this interview study kit
├── n8n/workflows/             importable price-alert workflow (optional)
├── ml/                        Python FastAPI: LightGBM risk forecaster + backtest engine (optional)
│   ├── quantedge_ml/          feature code shared by training and serving; backtest.py
│   ├── training/              fetch history, build features, walk-forward train
│   ├── app/main.py            FastAPI service (/health, /v1/volatility/predict, /v1/model/card, /v1/backtest/run)
│   ├── artifacts/             committed model, metrics, plots
│   └── tests/                 pytest
├── backend/                   Spring Boot (Maven)
│   ├── pom.xml                deps, Spotless, Checkstyle, JaCoCo
│   ├── Dockerfile             multi-stage build -> JRE alpine, non-root
│   └── src/main/
│       ├── java/com/quantedge/backend/
│       │   ├── controller/    REST (writes) + SSE endpoints
│       │   ├── resolver/      GraphQL (reads)
│       │   ├── service/       business logic (Order, Matcher, Wallet, Chat...)
│       │   │   ├── agent/     research agent: supervisor orchestrator, state machine, retry, specialist/ agents
│       │   │   ├── multimodal/ attachments, voice transcription, screenshot import
│       │   │   └── export/    PDF / CSV generators
│       │   ├── security/      JWT filter/service, OAuth2 handlers, rate limiter
│       │   ├── kafka/         producers, consumers, topic + serializer config
│       │   ├── cache/         Redis REST client + per-data-type caches (TTLs)
│       │   ├── external/      Finnhub / TwelveData / AlphaVantage / Razorpay clients
│       │   ├── rag/           chunking, ingestion, retrieval (BM25, RRF), eval harness
│       │   ├── graph/         Neo4j sync, queries, backfill (optional)
│       │   ├── ml/            ML client, nightly RiskForecastJob + scheduler (optional)
│       │   ├── aop/           @Auditable + AuditAspect
│       │   ├── scheduler/     price sync, news sync, order expiry, attachment purge
│       │   ├── sse/           OrderSseRegistry (emitters per user)
│       │   ├── entity/ repository/ dto/ mapper/ enums/ exception/
│       │   └── config/        Spring AI tools, guardrail props, health indicators
│       └── resources/
│           ├── application.properties
│           ├── db/migration/  V1..V28 Flyway
│           ├── graphql/schema.graphqls
│           └── rag/           gold_set.json, news_corpus.json, research_notes_corpus.json
├── backend/src/test/          unit + integration tests (H2 profile; Testcontainers ITs)
└── frontend/                  Next.js
    └── src/
        ├── app/               (app)/ logged-in pages, (auth)/ login+register, oauth2/callback
        ├── components/        feature folders: stocks, trade, chat, research, multimodal, risk, wallet...
        ├── hooks/             React Query hooks (useDashboard, usePlaceOrder, useOrderStream...)
        ├── lib/api/           REST client with 401 -> refresh -> retry
        ├── lib/graphql/       GraphQL query helpers
        ├── lib/auth/          token storage + single-flight refresh
        ├── lib/sse/           EventSource wrappers
        └── types/             TypeScript shapes
```

(`notes/` and `notes_hr/` at the repo root are separate, git-ignored study notes – not part of the app.)

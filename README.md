<p align="center">
  <img src="frontend/public/logo/logo-mark.svg" alt="Quant Edge logo" width="120">
</p>

<h1 align="center">Quant Edge</h1>

<p align="center">
  An AI-powered stock research and simulated trading platform. Research a symbol, place simulated trades against a Kafka-backed matching engine, ask an AI assistant or a multi-agent research desk, and see a machine-learning risk forecast for every stock, all quantified.
</p>

<p align="center">
  <img src="docs/images/hero-preview.png" alt="Quant Edge hero preview" width="900" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Next.js-000000?style=for-the-badge&logo=next.js&logoColor=white" alt="Next.js" />
  <img src="https://img.shields.io/badge/TypeScript-007ACC?style=for-the-badge&logo=typescript&logoColor=white" alt="TypeScript" />
  <img src="https://img.shields.io/badge/Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring_Boot-6DB33F?style=for-the-badge&logo=spring-boot&logoColor=white" alt="Spring Boot" />
  <img src="https://img.shields.io/badge/PostgreSQL-316192?style=for-the-badge&logo=postgresql&logoColor=white" alt="PostgreSQL" />
  <img src="https://img.shields.io/badge/Apache_Kafka-231F20?style=for-the-badge&logo=apache-kafka&logoColor=white" alt="Kafka" />
  <img src="https://img.shields.io/badge/Qdrant-000000?style=for-the-badge&logo=qdrant&logoColor=white" alt="Qdrant" />
  <img src="https://img.shields.io/badge/Groq-F55036?style=for-the-badge&logo=openai&logoColor=white" alt="Groq" />
  <img src="https://img.shields.io/badge/Redis-DC382D?style=for-the-badge&logo=redis&logoColor=white" alt="Redis" />
  <img src="https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white" alt="Docker" />
  <img src="https://img.shields.io/badge/Razorpay-0C2451?style=for-the-badge&logo=razorpay&logoColor=white" alt="Razorpay" />
  <img src="https://img.shields.io/badge/n8n-EA4B71?style=for-the-badge&logo=n8n&logoColor=white" alt="n8n" />
  <img src="https://img.shields.io/badge/Neo4j-008CC1?style=for-the-badge&logo=neo4j&logoColor=white" alt="Neo4j" />
  <img src="https://img.shields.io/badge/Python-3776AB?style=for-the-badge&logo=python&logoColor=white" alt="Python" />
  <img src="https://img.shields.io/badge/FastAPI-009688?style=for-the-badge&logo=fastapi&logoColor=white" alt="FastAPI" />
  <img src="https://img.shields.io/badge/LightGBM-02569B?style=for-the-badge&logoColor=white" alt="LightGBM" />
</p>

<p align="center">
  <a href="#overview">Overview</a> &middot;
  <a href="#key-features">Features</a> &middot;
  <a href="#tech-stack">Tech stack</a> &middot;
  <a href="#architecture">Architecture</a> &middot;
  <a href="#domain-model">Domain model</a> &middot;
  <a href="#key-data-flows">Data flows</a> &middot;
  <a href="#ai--agentic-architecture">AI</a> &middot;
  <a href="#price-alerts-optional">Price Alerts</a> &middot;
  <a href="#knowledge-graph-optional">Knowledge Graph</a> &middot;
  <a href="#ml-risk-forecaster-optional">ML Risk</a> &middot;
  <a href="#strategy-backtester-optional">Backtester</a> &middot;
  <a href="#api-surface">API</a> &middot;
  <a href="#documentation">Docs</a> &middot;
  <a href="#getting-started">Quickstart</a> &middot;
  <a href="#deployment">Deployment</a> &middot;
  <a href="#testing">Testing</a>
</p>

<p align="center"><img src="docs/images/hld.svg" alt="Architecture: a user reaches an nginx gateway that routes to the Next.js frontend and a Spring Boot backend (market data, orders, AI assistant, wallet) backed by Redis, Kafka, PostgreSQL, Qdrant, Groq and Razorpay" width="900"></p>

<p align="center"><sub>Market Data, Orders &amp; Portfolio, AI Assistant, Wallet and the Order Matcher are modules of one Spring Boot process, not separate services; all of them persist to the same PostgreSQL. nginx is the single-host proxy (Render uses Next.js rewrites instead), and JWT is verified inside the backend. Not drawn: the optional add-ons (n8n, Neo4j, and the Python ML service), each off by default and covered in its own section below.</sub></p>

## Overview

**Quant Edge** is an AI-powered stock research and simulated trading platform. It combines live
market data, a limit/stop order matching engine, and two purpose-built LLM surfaces — a
tool-calling chat assistant and a multimodal multi-agent research desk (a supervisor agent with
specialist agents for charts, filings, market data and verification) — to help a user research a
symbol, place simulated trades, and track a virtual portfolio. An optional Python service adds a
LightGBM model that forecasts each stock's volatility for the next 5 trading days, evaluated
walk-forward against standard baselines.

Reads go through GraphQL, writes go through REST, and fills/alerts/agent progress stream over SSE;
Kafka carries order-matching events internally and is never touched by the frontend.

## Key Features

- **Simulated trading & order matching** — market, limit, stop-loss, and stop-limit orders against
  a Kafka-backed matching engine, with live fill notifications pushed over SSE
  (`OrderStreamController`).
- **AI chat assistant** — a single-turn, tool-calling assistant (`ChatService`) over the user's
  portfolio, watchlist, order history, and RAG search; it can hand attached charts and PDFs to the
  specialist agents, and it can _stage_ a trade proposal but never execute one — only an explicit
  Accept click on the `PendingOrderCard` confirms it.
- **Multimodal research desk** — a supervisor agent (`ResearchAgentOrchestrator`, a
  plan/act/observe loop) that delegates to specialist agents: Chart Vision reads chart screenshots,
  the Document Analyst reads filing PDFs, Market Data gathers quotes/news/indicators, and a
  Verifier checks perceived numbers against real OHLC data before the report is written. Questions
  can be typed or spoken. Guardrails cover step count, per-tool timeout/retries, wall-clock time
  and a shared LLM-call budget, with a live SSE trace showing which agent did what. See
  [Multimodal Multi-Agent Research Desk](#multimodal-multi-agent-research-desk).
- **Broker screenshot import** — read a holdings screenshot from another broker into an editable,
  data-checked list to add to the watchlist.
- **Retrieval-augmented knowledge base** — daily Finnhub news and company data embedded locally
  (ONNX MiniLM) and stored in Qdrant, queried by both AI surfaces as a normal tool call.
- **Portfolio tools** — dashboard, watchlist with live quotes, stock comparison, an audit log (via
  AOP), a "time machine" portfolio replay, and PDF/CSV exports (iText7 / OpenCSV).
- **Simulated wallet top-up** — Razorpay Checkout (Test Mode) funds a virtual balance at a fixed
  $1 = 10 credits rate; no real money ever moves. HMAC-verified server-side, backed by an
  idempotent webhook.
- **Secure auth** — Spring Security with Google OAuth2 and JWT access/refresh tokens.
- **App shell** — shadcn/ui components, a collapsible sidebar, a Ctrl/Cmd+K command palette and
  light/dark themes; charts follow the theme. See [frontend/README.md](frontend/README.md).
- **Cache-first data layer** — Redis-backed caching (prices, charts, news, indicators, profiles) in
  front of Finnhub / Twelve Data / Alpha Vantage, so ~90% of page loads never hit an external API.
- **Price alerts _(webhook delivery optional, `N8N_ENABLED`)_** — set price-above/below,
  daily-move (% vs previous close) or RSI(14)-cross alerts from the `/alerts` page or any stock
  page; evaluated in-process against every synced price tick (never polled), toasted live over
  the existing order SSE stream, and optionally delivered to email/Telegram/Slack via a
  signed-webhook n8n workflow. See [Price Alerts](#price-alerts-optional).
- **Knowledge graph _(optional, `NEO4J_ENABLED`)_** — a Neo4j projection of
  companies/sectors/news/research notes, derived from and rebuildable from Postgres, powering
  `relatedCompanies`/`companyNewsGraph` GraphQL queries and an optional graph-expansion step in the
  research agent's RAG search. Off by default; nothing else depends on it being up. See
  [Knowledge Graph](#knowledge-graph-optional).
- **ML risk forecaster _(optional, `ML_ENABLED`)_** — a LightGBM model, served by a stateless
  FastAPI service, forecasts every stock's 5-day volatility after each US close. It drives risk
  badges with LOW / NORMAL / HIGH regime probabilities and their top drivers, a portfolio 1-day
  95% Value-at-Risk card, a risk-ranked watchlist, an SSE alert when a held stock turns
  high-risk, and a `/model` page with the walk-forward evaluation and live tracking. See
  [ML Risk Forecaster](#ml-risk-forecaster-optional).
- **Strategy backtester _(optional, `ML_ENABLED`)_** — test an SMA-crossover, RSI mean-reversion,
  Donchian-breakout or buy-and-hold rule on up to 10 years of a stock's daily prices, with
  next-open fills, slippage and commission, and compare it with holding SPY: equity and drawdown
  charts with trade markers, Sharpe/Sortino/drawdown/beta/alpha, and the last 50 runs saved. See
  [Strategy Backtester](#strategy-backtester-optional).

## Tech Stack

<div align="center">

<table>
  <tr>
    <th width="30%">Layer</th>
    <th width="70%">Technology</th>
  </tr>
  <tr><td><b>Frontend Framework</b></td><td>Next.js 16 (App Router / Turbopack), React 19</td></tr>
  <tr><td><b>Frontend Language</b></td><td>TypeScript</td></tr>
  <tr><td><b>CSS / UI kit</b></td><td>Tailwind CSS 4, shadcn/ui (Radix), lucide icons, cmdk command palette, next-themes light/dark</td></tr>
  <tr><td><b>Charts</b></td><td>TradingView Lightweight Charts</td></tr>
  <tr><td><b>State Management</b></td><td>React Query (TanStack)</td></tr>
  <tr><td><b>Animations</b></td><td>Framer Motion</td></tr>
  <tr><td><b>Backend Framework</b></td><td>Spring Boot 4</td></tr>
  <tr><td><b>Backend Language</b></td><td>Java 21</td></tr>
  <tr><td><b>API Layer</b></td><td>GraphQL (reads) + Spring MVC / REST (writes) + SSE (push)</td></tr>
  <tr><td><b>AI Framework</b></td><td>Spring AI 2.0</td></tr>
  <tr><td><b>LLM Provider</b></td><td>Groq (via Spring AI's OpenAI-compatible client): <code>gpt-oss-120b</code> for text, a vision model for images, Whisper for speech</td></tr>
  <tr><td><b>Documents</b></td><td>Apache PDFBox (PDF text extraction and page rendering)</td></tr>
  <tr><td><b>ML Service</b></td><td>Python 3.11, FastAPI, LightGBM (TreeSHAP explanations) — optional, <code>ML_ENABLED</code></td></tr>
  <tr><td><b>Vector Store</b></td><td>Qdrant</td></tr>
  <tr><td><b>Knowledge Graph</b></td><td>Neo4j (Community Edition, plain Bolt driver) — optional, <code>NEO4J_ENABLED</code></td></tr>
  <tr><td><b>Embeddings</b></td><td>Local ONNX (all-MiniLM-L6-v2) — Groq has no embeddings endpoint</td></tr>
  <tr><td><b>Message Broker</b></td><td>Apache Kafka</td></tr>
  <tr><td><b>Database</b></td><td>PostgreSQL (Spring Data JPA + Flyway migrations)</td></tr>
  <tr><td><b>Cache</b></td><td>Redis (Upstash REST-compatible)</td></tr>
  <tr><td><b>Security / Auth</b></td><td>Spring Security, Google OAuth2, JJWT</td></tr>
  <tr><td><b>Payments</b></td><td>Razorpay Checkout.js (Test Mode, wallet top-up only)</td></tr>
  <tr><td><b>Workflow Automation</b></td><td>n8n (Community Edition) — optional, <code>N8N_ENABLED</code>, delivers price-alert notifications only</td></tr>
  <tr><td><b>File Exports</b></td><td>iText7 (PDF), OpenCSV (CSV)</td></tr>
  <tr><td><b>Testing</b></td><td>JUnit, Mockito, Testcontainers, Jacoco</td></tr>
  <tr><td><b>DevOps</b></td><td>Docker Compose, nginx reverse proxy, Render Blueprint</td></tr>
</table>

</div>

## Architecture

### Component Interaction

```mermaid
flowchart TB
    UI["Next.js UI<br/>(Frontend)"]
    API["Spring Boot API<br/>(Logic Gateway)"]
    Kafka["Kafka<br/>(Message Queue)"]
    DB["PostgreSQL<br/>(Data JPA / Flyway)"]
    Qdrant["Qdrant<br/>(Vector Store)"]
    LLM["Groq<br/>(Spring AI)"]
    ML["ML Service<br/>(FastAPI + LightGBM, optional)"]

    UI <--> API
    API <--> Kafka
    API <--> DB
    API <--> Qdrant
    API <--> LLM
    API -.-> ML

    style UI fill:#D9EEF7,stroke:#000,stroke-width:2px,color:#000
    style API fill:#DCEBC3,stroke:#000,stroke-width:2px,color:#000
    style Kafka fill:#FF9900,stroke:#000,stroke-width:2px,color:#000
    style DB fill:#316192,stroke:#000,stroke-width:2px,color:#FFF
    style Qdrant fill:#F8E7A6,stroke:#000,stroke-width:2px,color:#000
    style LLM fill:#DDB7ED,stroke:#000,stroke-width:2px,color:#000
    style ML fill:#E2E8F0,stroke:#000,stroke-width:2px,stroke-dasharray: 5 5,color:#000
```

### Layered Design

```mermaid
flowchart TB
    U["User / Client"]

    subgraph F["Next.js Frontend"]
        UI["Dashboards, Trading & Chat UI"]
        Charts["Lightweight Charts"]
    end

    subgraph B["Spring Boot Backend"]
        SEC["OAuth2 & JWT Security"]

        subgraph API["API Layer"]
            REST["REST Controllers - writes"]
            GQL["GraphQL Resolvers - reads"]
            SSE["SSE Controllers - push"]
        end

        ORD["OrderService & OrderMatcherService"]
        AI["ChatService & ResearchAgentOrchestrator"]
        EXP["PDF / CSV Exporter"]
        WAL["Wallet Service"]
        SCHED["PriceSyncScheduler"]
        RISK["RiskForecastJob<br/>(optional, ML_ENABLED)"]
        KFP["Kafka Producer"]
        KFC["Kafka Consumer"]

        SEC --> REST
        SEC --> GQL
        REST --> ORD
        REST --> AI
        REST --> EXP
        REST --> WAL
        GQL --> ORD
        SCHED --> KFP
        KFC --> ORD
        ORD --> SSE
        AI --> SSE
        RISK --> SSE
    end

    subgraph D["Data Layer"]
        PG[("PostgreSQL")]
        RD[("Redis Cache")]
        QD[("Qdrant Vector Store")]
        KT[("Kafka: stock-prices topic")]
    end

    subgraph Ext["External Services"]
        MKT["Finnhub / Twelve Data / Alpha Vantage"]
        GROQ["Groq LLM"]
        RZP["Razorpay"]
        MLS["ML Service (FastAPI)"]
    end

    U -->|"HTTPS"| F
    F -->|"REST / GraphQL"| API
    SSE -->|"SSE stream"| F

    ORD --> PG
    ORD --> RD
    GQL --> PG
    GQL --> RD
    EXP --> PG
    WAL --> PG
    AI --> QD
    AI --> GROQ
    WAL --> RZP
    SCHED --> MKT
    SCHED --> RD
    RISK --> RD
    RISK --> PG
    RISK --> MLS
    KFP --> KT
    KT --> KFC
```

## Domain Model

### Class Diagram

Simplified view of the core domain — request/response DTOs, mappers, and repositories are
omitted for clarity. Full detail lives under `backend/src/main/java/com/quantedge/backend/`.

```mermaid
classDiagram
    direction LR

    class User {
        UUID id
        String email
        BigDecimal balance
        Role role
        AuthProvider authProvider
    }

    class Company {
        UUID id
        String symbol
        String name
        String sector
        String exchange
    }

    class Portfolio {
        UUID id
        int quantity
        BigDecimal averageCost
    }

    class Order {
        UUID id
        OrderSide side
        OrderType type
        int quantity
        OrderStatus status
        BigDecimal limitPrice
        BigDecimal stopPrice
        TimeInForce timeInForce
    }

    class OrderExecution {
        UUID id
        BigDecimal executionPrice
        int executedQuantity
        Instant executedAt
    }

    class Watchlist {
        UUID id
        Instant createdAt
    }

    class WalletTransaction {
        UUID id
        String razorpayOrderId
        long amountUsdCents
        BigDecimal creditsAwarded
        WalletTransactionStatus status
    }

    class AuditLog {
        UUID id
        String action
        String entityType
        String entityId
    }

    class ChatHistory {
        UUID id
        String role
        String content
        String toolCalls
    }

    class ResearchNote {
        UUID id
        String title
        String content
        String generatedBy
    }

    class AgentRun {
        UUID id
        String goal
        AgentRunStatus status
        int maxSteps
        int stepCount
    }

    class AgentStep {
        UUID id
        int stepNumber
        AgentStepPhase phase
        String toolName
        String toolInput
        String toolOutput
    }

    class PendingAction {
        UUID id
        PendingActionType type
        String requestJson
        PendingActionStatus status
    }

    class OrderService {
        +buy(user, symbol, qty) OrderResponse
        +sell(user, symbol, qty) OrderResponse
        +placeOrder(user, request) PlacedOrderResponse
        +cancelOrder(user, orderId) PlacedOrderResponse
    }

    class OrderMatcherService {
        +matchSymbol(symbol, price) void
        +attemptFill(orderId, price) void
    }

    class ChatService {
        +handle(user, message) ChatResponse
    }

    class ChatTools {
        +placeOrder(request) stages a proposal
        +getDashboard() ...
        +analyzeAttachment(...) ...
    }

    class PendingOrderService {
        +stage(user, request) proposalId
        +confirm(user, id) OrderResponse
        +cancel(user, id) void
    }

    class ResearchAgentOrchestrator {
        +startRun(user, symbol) AgentRun
        -plan(context) Action
        -execute(toolCall) Observation
    }

    class ResearchAgentTools {
        +getCompanyProfile(symbol)
        +getRecentNews(symbol)
        +getMarketIndicator(symbol)
        +queryKnowledgeBase(query)
    }

    User "1" --> "0..*" Order
    User "1" --> "0..*" Portfolio
    User "1" --> "0..*" Watchlist
    User "1" --> "0..*" WalletTransaction
    User "1" --> "0..*" AuditLog
    User "1" --> "0..*" ChatHistory
    User "1" --> "0..*" ResearchNote
    User "1" --> "0..*" AgentRun
    User "1" --> "0..*" PendingAction

    Company "1" --> "0..*" Order
    Company "1" --> "0..*" Portfolio
    Company "1" --> "0..*" Watchlist
    Company "1" --> "0..*" ResearchNote
    Company "1" --> "0..*" AgentRun

    Order "1" --> "0..*" OrderExecution
    AgentRun "1" --> "0..*" AgentStep
    AgentRun "1" --> "0..1" PendingAction

    OrderService --> OrderMatcherService : books orders matched by
    ChatService --> ChatTools : invokes
    ChatTools --> PendingOrderService : stages via
    PendingOrderService --> OrderService : confirms via
    ResearchAgentOrchestrator --> ResearchAgentTools : invokes
```

### Entity-Relationship Diagram

21 tables in all, created by 28 Flyway migrations (`V1`–`V28`). The 17 below cover identity/auth,
trading, AI surfaces, and payments; the optional price-alert tables (`alerts`,
`notification_outbox`) are in [Price Alerts](#price-alerts-optional), `risk_forecasts` is in
[ML Risk Forecaster](#ml-risk-forecaster-optional), and `backtest_runs` is in
[Strategy Backtester](#strategy-backtester-optional).

```mermaid
erDiagram
    USERS ||--o{ ORDERS : places
    USERS ||--o{ PORTFOLIOS : holds
    USERS ||--o{ WATCHLISTS : tracks
    USERS ||--o{ AUDIT_LOGS : generates
    USERS ||--o{ CHAT_HISTORY : writes
    USERS ||--o{ RESEARCH_NOTES : owns
    USERS ||--o{ WALLET_TRANSACTIONS : funds
    USERS ||--o{ AGENT_RUNS : starts
    USERS ||--o{ PENDING_ACTIONS : proposes
    USERS ||--o{ REFRESH_TOKENS : issues
    USERS ||--o{ ATTACHMENTS : uploads

    COMPANIES ||--o{ ORDERS : traded_in
    COMPANIES ||--o{ PORTFOLIOS : composes
    COMPANIES ||--o{ WATCHLISTS : listed_in
    COMPANIES ||--o{ RESEARCH_NOTES : subject_of
    COMPANIES ||--o{ AGENT_RUNS : researched_in

    ORDERS ||--o{ ORDER_EXECUTIONS : fills

    AGENT_RUNS ||--o{ AGENT_STEPS : logs
    AGENT_RUNS |o--o| PENDING_ACTIONS : may_raise
    AGENT_RUNS ||--o{ AGENT_RUN_ATTACHMENTS : uses
    ATTACHMENTS ||--o{ AGENT_RUN_ATTACHMENTS : linked_in

    USERS {
        uuid id PK
        string email UK
        string password_hash
        decimal balance
        enum role
        enum auth_provider
        boolean email_verified
    }

    COMPANIES {
        uuid id PK
        string symbol
        string name
        string sector
        string industry
        string exchange
    }

    PORTFOLIOS {
        uuid id PK
        uuid user_id FK
        uuid company_id FK
        int quantity
        decimal average_cost
    }

    ORDERS {
        uuid id PK
        uuid user_id FK
        uuid company_id FK
        enum side
        enum type
        int quantity
        enum status
        decimal limit_price
        decimal stop_price
        enum time_in_force
        uuid idempotency_key
    }

    ORDER_EXECUTIONS {
        uuid id PK
        uuid order_id FK
        decimal execution_price
        int executed_quantity
        timestamp executed_at
    }

    WATCHLISTS {
        uuid id PK
        uuid user_id FK
        uuid company_id FK
    }

    AUDIT_LOGS {
        uuid id PK
        uuid user_id FK
        string action
        string entity_type
        string entity_id
        string ip_address
    }

    CHAT_HISTORY {
        uuid id PK
        uuid user_id FK
        string role
        string content
        string tool_calls
    }

    RESEARCH_NOTES {
        uuid id PK
        uuid user_id FK
        uuid company_id FK
        string title
        string content
        string generated_by
    }

    AGENT_RUNS {
        uuid id PK
        uuid user_id FK
        uuid company_id FK
        string goal
        enum status
        int max_steps
        int step_count
        uuid final_report_id
    }

    AGENT_STEPS {
        uuid id PK
        uuid agent_run_id FK
        int step_number
        string agent_name
        enum phase
        string tool_name
        string tool_input
        string tool_output
    }

    ATTACHMENTS {
        uuid id PK
        uuid user_id FK
        enum kind
        string mime_type
        string sha256
        int page_count
        bytes content
        string extracted_text
        timestamp content_purged_at
    }

    AGENT_RUN_ATTACHMENTS {
        uuid agent_run_id FK
        uuid attachment_id FK
    }

    PENDING_ACTIONS {
        uuid id PK
        uuid user_id FK
        uuid agent_run_id FK
        enum type
        string request_json
        enum status
    }

    WALLET_TRANSACTIONS {
        uuid id PK
        uuid user_id FK
        string razorpay_order_id UK
        string razorpay_payment_id
        bigint amount_usd_cents
        decimal credits_awarded
        enum status
    }

    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        timestamp expires_at
        boolean revoked
    }

    OAUTH_CODES {
        uuid id PK
        string code UK
        uuid user_id
        timestamp expires_at
    }
```

## Key Data Flows

Sequence diagrams for the platform's four core end-to-end interactions.

### 1. Order Placement & Matching (SSE fill notification)

Orders are matched asynchronously against periodic price syncs, not synchronously at placement
time — placing a limit/stop order only ever books it; a fill happens later, whenever a price event
crosses the order's trigger.

```mermaid
sequenceDiagram
    actor User
    participant UI as Next.js UI
    participant API as OrderController
    participant Svc as OrderService
    participant DB as PostgreSQL
    participant Sched as PriceSyncScheduler
    participant Prod as StockPriceProducer
    participant Kafka as Kafka (stock-prices)
    participant Cons as OrderMatcherConsumer
    participant Match as OrderMatcherService
    participant Stream as OrderStreamController

    User->>UI: Place limit/stop order
    UI->>API: POST /api/v1/orders
    API->>Svc: placeOrder(user, request)
    Svc->>DB: INSERT order (status = OPEN)
    Svc-->>API: PlacedOrderResponse
    API-->>UI: 200 OK (order booked)

    Note over Sched,Kafka: independent of order placement
    Sched->>Prod: syncPrice(symbol)
    Prod->>Kafka: publish PriceEventMessage
    Kafka->>Cons: onPriceEvent(message)
    Cons->>Match: matchSymbol(symbol, price)
    Match->>DB: find OPEN orders for symbol
    Match->>Match: attemptFill(orderId, price)
    alt trigger condition met
        Match->>DB: UPDATE order (status = FILLED) + order_execution row
        Match->>Stream: push fill event
        Stream-->>UI: SSE: order filled
        UI-->>User: live fill notification
    else no match
        Match->>DB: leave order OPEN
    end
```

### 2. AI Chat — Trade Proposal Staging & Confirmation

The LLM can only **stage** a trade; execution requires a real authenticated HTTP request the user
triggers by clicking Accept — the model can never confirm a trade on its own.

```mermaid
sequenceDiagram
    actor User
    participant UI as Next.js Chat UI
    participant API as ChatController
    participant Svc as ChatService
    participant Tools as ChatTools
    participant Groq as Groq LLM
    participant Pending as PendingOrderService (pending_actions)
    participant Confirm as PendingOrderController
    participant OrderSvc as OrderService

    User->>UI: "Buy 10 shares of AAPL"
    UI->>API: POST /api/v1/chat
    API->>Svc: handle(user, message)
    Svc->>Groq: chat completion + tool schema
    Groq-->>Svc: tool_call: placeOrder(AAPL, 10, BUY)
    Svc->>Tools: placeOrder(...) stages only
    Tools->>Pending: store proposal (one PENDING row per user)
    Tools-->>Svc: proposal id
    Svc->>Groq: tool result -> final assistant reply
    Groq-->>Svc: "Here's a proposal to review"
    Svc-->>API: reply + PendingOrderCard payload
    API-->>UI: 200 OK
    UI-->>User: renders PendingOrderCard

    User->>UI: clicks Accept
    UI->>Confirm: POST /api/v1/chat/pending-order/confirm
    Confirm->>Pending: fetch + invalidate proposal
    Confirm->>OrderSvc: buy(user, symbol, quantity)
    OrderSvc-->>Confirm: OrderResponse
    Confirm-->>UI: 200 OK (order executed)
    UI-->>User: trade confirmed
```

### 3. Research Agent Run (supervisor + specialists, live SSE trace)

The supervisor loops on its own until it decides it has enough information, subject to the
guardrails in [AI / Agentic Architecture](#ai--agentic-architecture). Every tool it holds is a
handoff to a specialist agent (see
[Multimodal Multi-Agent Research Desk](#multimodal-multi-agent-research-desk)).

```mermaid
sequenceDiagram
    actor User
    participant UI as ResearchAgentBody
    participant API as ResearchAgentController
    participant Orc as Supervisor (ResearchAgentOrchestrator)
    participant Groq as Groq LLM
    participant Spec as Specialist agents
    participant Trace as SseTraceService
    participant DB as PostgreSQL (agent_runs/steps)

    User->>UI: Research "TSLA" (+ optional question, chart, PDF)
    UI->>API: POST /api/v1/agent/research/TSLA {objective, attachmentIds}
    API->>Orc: runResearch(user, symbol, goal, attachmentIds)
    Orc->>DB: INSERT AgentRun (status = RUNNING)
    API-->>UI: 202 Accepted (sessionId)
    UI->>API: GET /api/v1/agent/trace/{sessionId} (SSE)
    API->>Trace: subscribe(sessionId)

    loop until final answer or max-steps
        Orc->>Groq: PLAN (conversation so far)
        Groq-->>Orc: next tool call(s) or final answer
        Orc->>Trace: emit "plan" event
        Trace-->>UI: SSE plan step

        alt model requests a handoff
            Orc->>Trace: emit "handoff" event
            Orc->>Spec: analyzeChart / analyzeDocument / getMarketData / verifyClaims
            Spec->>Groq: specialist call (vision or text model)
            Spec->>DB: INSERT AgentStep (agent_name = specialist)
            Spec->>Trace: emit "specialist_result" / "verification" event
            Spec-->>Orc: structured result or "Error executing <tool>..."
            Orc->>DB: INSERT AgentStep (TOOL_CALL, OBSERVATION)
            Trace-->>UI: SSE step update, tagged with the agent
        else model returns final answer
            Orc->>DB: INSERT AgentStep (FINAL)
        end
    end

    Orc->>DB: save ResearchNote (deterministic, not an LLM tool)
    Orc->>DB: UPDATE AgentRun (status = COMPLETE)
    Orc->>Trace: emit "complete" event
    Trace-->>UI: SSE complete
    UI-->>User: renders research report
```

### 4. Wallet Top-Up (Razorpay Checkout, Test Mode)

No real money moves — Razorpay Test Mode issues a virtual authorization that credits the user's
in-app balance at $1 = 10 credits, verified twice: once synchronously via HMAC signature, once
idempotently via webhook as a backstop.

```mermaid
sequenceDiagram
    actor User
    participant UI as Next.js Wallet UI
    participant API as WalletController
    participant Razorpay as Razorpay API
    participant Checkout as Checkout.js (client-side modal)
    participant Verify as Verify-Payment Endpoint
    participant Webhook as Razorpay Webhook Endpoint
    participant DB as PostgreSQL (wallet_transactions)

    User->>UI: Enter top-up amount
    UI->>API: POST /api/v1/wallet/order
    API->>Razorpay: create Order (server-side)
    Razorpay-->>API: order id
    API-->>UI: order id + key id
    UI->>Checkout: open Checkout.js modal
    User->>Checkout: complete test payment
    Checkout-->>UI: payment id, order id, signature

    UI->>Verify: POST /api/v1/wallet/verify (JWT-authenticated)
    Verify->>Verify: validate HMAC-SHA256 signature
    alt signature valid
        Verify->>DB: INSERT wallet_transaction, credit users.balance
        Verify-->>UI: 200 OK (balance updated)
    else signature invalid
        Verify-->>UI: 400 Bad Request
    end

    par async backstop
        Razorpay->>Webhook: payment.captured (X-Razorpay-Signature)
        Webhook->>Webhook: verify signature
        alt RAZORPAY_WEBHOOK_SECRET configured
            Webhook->>DB: idempotent credit (no-op if already applied)
        else not configured
            Webhook-->>Razorpay: 503 (refuses unverifiable request)
        end
    end
```

## AI / Agentic Architecture

QuantEdge has two distinct AI surfaces built on Spring AI + Groq (OpenAI-compatible client) +
Qdrant. They are deliberately separate rather than one shared code path:

- **Chat assistant** (`ChatService`, `ChatController` — `POST /api/v1/chat`): a single-turn
  request/response over the user's full tool surface (`ChatTools`) — portfolio/dashboard/
  watchlist reads, watchlist mutation, order history, RAG search, and staging a trade proposal.
  Spring AI's built-in tool-calling loop handles this turn's back-and-forth internally.
- **Research agent** (`ResearchAgentOrchestrator`, `ResearchAgentController` —
  `POST /api/v1/agent/research/{symbol}` + SSE trace at `GET /api/v1/agent/trace/{sessionId}`): a
  multi-step, explicitly-looped **supervisor** that plans its own research strategy for a stock
  symbol and delegates the work to specialist agents instead of following a fixed script. See
  [Multimodal Multi-Agent Research Desk](#multimodal-multi-agent-research-desk).

### From a hardcoded pipeline to a plan/act/observe loop

The research agent used to run five fixed steps in a fixed order — fetch profile, fetch news,
fetch indicators, one LLM synthesis call, save — regardless of whether each source was actually
useful for the symbol in question. `ResearchAgentOrchestrator` replaces that with an explicit
loop: the model decides which of its tools to call, in what order, how many times, and when it has
enough information to stop.

```mermaid
flowchart TB
    Start([Goal: research a symbol]) --> Plan["Plan<br/>model decides next action"]
    Plan -->|no tool calls| Final["Final response<br/>Markdown report"]
    Plan -->|tool calls| Execute["Execute<br/>handoff to a specialist agent"]
    Execute --> Observe["Observe<br/>result or failure fed back as a message"]
    Observe -->|failure| Replan["Replan<br/>model reacts to the gap"]
    Observe -->|success| Plan
    Replan --> Plan
    Final --> Save["Deterministic save<br/>ResearchNote, not an LLM tool"]
    Save --> Done([complete])

    Plan -. max steps exceeded .-> Forced["Forced final synthesis<br/>no more tool calls allowed"]
    Forced --> Save
```

Each iteration is one of seven explicit phases (`AgentStepPhase`: `PLAN`, `TOOL_CALL`,
`OBSERVATION`, `REPLAN`, `VALIDATE`, `AWAITING_APPROVAL`, `FINAL`), persisted as an `AgentStep`
row and streamed live over the SSE trace (`SseTraceService`) as `planning` / `plan` / `tool_call` /
`observation` / `replan` / `validate` / `awaiting_approval` / `final` / `saving_report` /
`complete` / `error` events. The agent team adds `handoff`, `specialist_start`,
`specialist_result` and `verification` events. The frontend's
`ResearchAgentBody` renders each phase distinctly instead of a flat step list.

### State and memory

Each run is a persisted `AgentRun` row (`agent_runs` table: goal, status, step count, final report
link) with one `AgentStep` row per iteration (`agent_steps` table). This is the agent's task state
and memory:

- **Short-term** — within a run, the growing `List<Message>` conversation (including every past
  tool call and its result) is replayed back to the model each iteration, so it "remembers" what
  it already tried.
- **Long-term** — once a run completes, its `AgentRun`/`AgentStep` rows and the saved
  `ResearchNote` are durable and queryable, unlike the old `SseTraceService`-only trace, which was
  in-memory and lost after ~2 hours or a server restart.

### Tool selection and permission boundary

Each agent gets its tools from `AgentToolRegistry` by category, never from the chat assistant's
`ChatTools` bean. The supervisor's `ChatModel` is given only `DELEGATE` (the four handoffs in
`SupervisorDelegationTools`) and `PROPOSE_TRADE` (`AgentProposalTools#proposeTrade`, which only
stages a proposal for the user to Accept). The read-only data tools (`ResearchAgentTools`:
`getCompanyProfile`, `getRecentNews`, `getMarketIndicator`, `queryKnowledgeBase`) belong to the
Market Data specialist alone, and the specialists that read user files have no tools at all.
These boundaries are enforced by Java wiring, not by a prompt instruction the model could be
talked out of.

`queryKnowledgeBase` is available to both surfaces as a normal tool call: the model decides for
itself when it needs RAG (historical context, analyst commentary) versus when the raw
profile/news/indicator data is enough — there's no mandatory retrieval step.

### Guardrails and failure recovery

`AgentGuardrailProperties` (`quantedge.ai.agent.*`) bounds the loop:

| Property               | Default | Purpose                                                                 |
| ---------------------- | ------- | ----------------------------------------------------------------------- |
| `max-steps`            | 8       | Hard cap on plan/act/observe iterations before a forced final synthesis |
| `tool-timeout-seconds` | 15      | Per tool-call timeout before it's treated as a failed observation       |
| `tool-max-retries`     | 2       | Retries for a single tool call after a transient failure (e.g. a 429)   |
| `run-timeout-seconds`  | 120     | Wall-clock budget for the whole run, independent of step count          |

Every data tool (`ResearchAgentTools`) and `proposeTrade` routes through `RetryingToolExecutor`,
which applies the timeout/retry budget and always returns a result (an
`"Error executing <tool>: ..."` string on exhausted retries) rather than throwing into the
conversation. The supervisor's handoff tools don't retry (a retry would spend the shared LLM
budget), but they also turn any specialist failure into an `"Error executing <tool>: ..."`
observation. The orchestrator inspects each tool
result: a failure is traced and persisted as a `REPLAN` step and fed back to the model as an
observation, so the next `PLAN` iteration can react to it — try an alternative tool, retry with
different arguments, or proceed with an explicit caveat — the same way the old pipeline's
try/catch degradation worked, but as a model decision instead of hardcoded fallback text. If the
model still hasn't produced a final answer at `max-steps`, the orchestrator forces one final
tool-free call asking it to synthesize a report from whatever was gathered, and marks the run
`MAX_STEPS_REACHED` rather than failing outright.

### Deterministic trade authorization

Trade execution is never gated by the LLM alone. `ChatTools#placeOrder` can only **stage** a
proposal (`PendingOrderService`, one per user, persisted in `pending_actions` so it survives a restart); there is no tool the model can call to
execute or discard it. The only way a staged trade is executed or discarded is a real
authenticated HTTP request to `POST /api/v1/chat/pending-order/confirm` or `.../cancel`
(`PendingOrderController`), triggered exclusively by the user clicking Accept/Reject on the
`PendingOrderCard` in the UI — never by the model interpreting a "yes"/"no" chat message. This
replaced the previous design, where a system-prompt instruction was the only thing stopping the
model from confirming a trade on its own. See [Chat flow](#2-ai-chat--trade-proposal-staging--confirmation)
above for the full sequence.

## Multimodal Multi-Agent Research Desk

Users research with evidence that isn't text: a chart screenshot, an earnings PDF, a holdings page
from another broker, a question they'd rather say than type. The research agent is a
**supervisor** that hands each piece of evidence to a **specialist agent** built for it. A
**verifier** checks what the specialists perceived against QuantEdge's own market data before the
report is written.

```mermaid
flowchart LR
    Voice["Voice question"] -->|"Whisper STT<br/>(input adapter, not an agent)"| Goal["Goal / chat message"]
    Goal --> Sup["Supervisor<br/>ResearchAgentOrchestrator<br/>gpt-oss-120b"]
    Chart["Chart screenshot<br/>or 'Ask about this chart'"] --> Store[("attachments<br/>sanitized")]
    Pdf["Filing PDF"] --> Store
    Store -. "ids scoped to the run" .-> Sup
    Sup -->|analyzeChart| CV["Chart Vision<br/>qwen3.8-27b, no tools"]
    Sup -->|analyzeDocument| DA["Document Analyst<br/>PDFBox text, vision for scanned pages, no tools"]
    Sup -->|getMarketData| MD["Market Data<br/>profile, news, indicators, RAG"]
    Sup -->|verifyClaims| V["Verifier<br/>claims vs ground-truth OHLC"]
    CV -->|ChartReading| Sup
    DA -->|FilingDigest with page cites| Sup
    MD -->|summary| Sup
    V -->|CONFIRMED / CONTRADICTED / UNVERIFIABLE| Sup
    Sup -->|proposeTrade| Card["PendingOrderCard<br/>user must click Accept"]
    Sup --> Report["Report saved as ResearchNote"]
```

| Agent                   | Model                                                    | Tools                                                                                                           | Returns                                                            |
| ----------------------- | -------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------ |
| **Supervisor**          | `GROQ_MODEL`                                             | `analyzeChart`, `analyzeDocument`, `getMarketData`, `verifyClaims`, `proposeTrade`                              | final report                                                       |
| **Chart Vision**        | `GROQ_VISION_MODEL`                                      | none                                                                                                            | `ChartReading`: trend, levels, patterns, indicators, confidence    |
| **Document Analyst**    | `GROQ_MODEL` on extracted text; vision for scanned pages | none                                                                                                            | `FilingDigest`: metrics with page numbers, guidance, risks         |
| **Market Data**         | `GROQ_MODEL`                                             | `ResearchAgentTools` (profile, news, indicators, knowledge base)                                                | text summary                                                       |
| **Verifier**            | `GROQ_MODEL`                                             | none: ground truth is fetched in code (90 daily candles: price, 30-session and full-window low/high, SMA 20/50) | `Verification`: each claim CONFIRMED / CONTRADICTED / UNVERIFIABLE |
| **Portfolio Extractor** | `GROQ_VISION_MODEL`                                      | none                                                                                                            | `ExtractedHoldings`, used by screenshot import                     |

### Why it needs several agents and several modalities

| Need                               | Why one agent can't do it                                                                                                                                                                                                                                        |
| ---------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Each input needs a different model | The planner (`gpt-oss-120b`) reads text only. Images need a vision model and speech needs Whisper. Routing each input to the right model is the specialization.                                                                                                  |
| Vision models misread numbers      | Chart Vision might read "support at $180". The Verifier checks that against real OHLC data computed in code. A model grading its own reading is weak; a separate agent with ground truth is not.                                                                 |
| Prompt injection through files     | Text in a PDF or image can say "buy 1000 TSLA". The specialists that read files have **no tools at all**, and only the supervisor can call `proposeTrade`, which still needs the user's Accept click. That boundary exists only because the agents are separate. |
| Context isolation                  | A 30-page filing would flood the planner's context. The Document Analyst returns a structured digest with page citations instead.                                                                                                                                |

Voice is honestly an **input adapter**, not an agent: `POST /api/v1/voice/transcribe` turns a
recording into text that lands in the input box for the user to check before sending. Audio is
never stored.

### Guardrails specific to the agent team

- **Verification gates.** If the supervisor tries to finish while specialist perceptions are
  still unverified, it is nudged once to call `verifyClaims`. If the verifier marked any claim
  CONTRADICTED, report validation fails unless the report discusses the verification result.
- **One shared LLM budget.** All agents in a run share `quantedge.ai.multimodal.max-llm-calls-per-run`
  (default 14) to stay inside Groq's 30 requests/min. Specialists must leave one call in reserve,
  so the supervisor can always write a final answer.
- **Attachment scoping.** A run is linked to at most 5 attachments the user owns
  (`agent_run_attachments`). A model-supplied id outside that set is refused, so a tool argument
  can't reach another run's or another user's file.
- **Sanitized intake** (`POST /api/v1/attachments`). The file type comes from magic bytes, not
  the declared content type. Images are decoded and re-encoded as PNG (strips EXIF), downscaled
  to a 1568 px long edge, and refused above 40 megapixels. PDFs are limited to 10 MB and 30
  pages; their per-page text is extracted with PDFBox and shown to models inside
  `<untrusted_document>` tags. Raw bytes are purged after 7 days; the extracted text is kept.
- **Structured outputs.** Each specialist returns a typed record (Spring AI
  `BeanOutputConverter`), with one corrective retry on a parse failure.

### Where it shows up

- **Research** page and stock page: attach charts or PDFs, ask by voice, or click **Ask about
  this chart** on any price chart, which snapshots the chart as drawn (overlays included) for
  Chart Vision. The live trace tags every step with the agent that produced it, and verifier
  rows are green (confirmed) or red (contradicted).
- **Chat**: attach files to a message. The chat assistant's `analyzeAttachment` tool hands each
  file to the matching specialist, and the reply is marked as a perception to check against
  live quotes. The chat model itself never sees raw media.
- **Portfolio → Import from screenshot** (`POST /api/v1/portfolio/import-screenshot`): the
  Portfolio Extractor reads a holdings screenshot, and each row is checked in code. The ticker
  must exist in `companies`, and an average cost must sit inside the 52-week range, which catches
  misread digits. The user reviews an editable table and can add tickers to the watchlist. No
  order is ever staged.

Set `MULTIMODAL_ENABLED=false` (or leave `GROQ_VISION_MODEL` blank) to switch the upload, voice
and import endpoints off; they then answer 503 and text-only research keeps working.

## Price Alerts (optional)

Create, pause, resume and delete alerts on the `/alerts` page (or "Set alert" on a stock page),
backed by `POST/PUT/DELETE /api/alerts` and the `alerts` GraphQL query. Evaluated entirely
in-process, never polled by anything external. A fired alert shows as a toast in the app. Off by default (`N8N_ENABLED=false`) — alerts still fire, record, and push a
live SSE update with the flag off; only the outbound webhook notification is affected.

```mermaid
sequenceDiagram
    actor User
    participant API as AlertController
    participant Kafka as Kafka (stock-prices)
    participant Eval as AlertEvaluationService
    participant DB as PostgreSQL (alerts, notification_outbox)
    participant SSE as OrderSseRegistry
    participant Disp as NotificationDispatcher
    participant N8N as n8n workflow

    User->>API: POST /api/alerts (symbol, condition, threshold)
    API->>DB: INSERT alert (status = ACTIVE)

    Note over Kafka,Eval: a second, independent consumer group -<br/>never touches order matching
    Kafka->>Eval: onPriceEvent(symbol, price)
    Eval->>DB: claim fire (atomic UPDATE, cooldown-gated)
    alt claimed
        Eval->>DB: INSERT notification_outbox row (same transaction)
        Eval->>SSE: push "alert-fired" event
        SSE-->>User: live notification
    else already fired within cooldown
        Eval->>Eval: no-op
    end

    loop every 10s, only if N8N_ENABLED
        Disp->>DB: find PENDING/FAILED outbox rows
        Disp->>N8N: POST signed webhook (HMAC-SHA256 + timestamp)
        alt delivered
            Disp->>DB: mark SENT
        else failed
            Disp->>DB: mark FAILED, schedule retry with backoff
        end
    end
```

- **Condition types.** `threshold` means something different for each:

  | Type                                  | `threshold`        | Fires when                                                       |
  | ------------------------------------- | ------------------ | ---------------------------------------------------------------- |
  | `PRICE_ABOVE` / `PRICE_BELOW`         | a price            | the synced price is past it                                      |
  | `PCT_CHANGE_UP` / `PCT_CHANGE_DOWN`   | a percent, 0.1–50  | the move against the cached quote's previous close is that far   |
  | `RSI_CROSS_ABOVE` / `RSI_CROSS_BELOW` | an RSI level, 1–99 | RSI(14) crosses the level on this tick (not while it stays past) |

  The percent move reads the previous close from the Finnhub quote the price sync caches just
  before publishing the tick, so the Kafka message is unchanged. RSI uses the same Wilder
  smoothing as the stock page's RSI panel (`TechnicalIndicators`), over cached daily bars from
  `DailyBarsService` with the tick price folded in as the latest close. The last RSI per symbol is
  kept in Redis (`rsi-last:{symbol}`), so the first tick after an RSI alert is created only seeds
  it. RSI and the percent move are computed at most once per symbol per tick, and only when an
  alert of that kind is active. Fired events and webhook payloads carry `observedValue`: the
  price, percent move or RSI that met the condition.

- **Evaluation** (`AlertEvaluationService`) hooks into the `stock-prices` Kafka topic via its own
  consumer group (`AlertEvaluatorConsumer`) — a separate subscription, not a change to
  `OrderMatcherConsumer`, so a failure here can never affect order matching.
- **Cooldown / no double-fire** is enforced by an atomic DB claim
  (`AlertRepository#claimFire`), not a cache or in-memory lock — correct even if the active-alerts
  Redis cache is stale.
- **Notification delivery** (`NotificationDispatcher`) signs each webhook with HMAC-SHA256 over
  `timestamp + "." + body`, retries with backoff, and marks a row `DEAD` after
  `n8n.dispatcher.max-attempts`. The payload carries no PII — no user id, no email — only the
  alert/market facts; see `docs/n8n-setup.md` for the imported workflow and channel setup.

Run it locally with `docker compose --profile local up` (starts a `local`-profile `n8n` container
bound to `127.0.0.1:5678`) and set `N8N_ENABLED=true` plus `N8N_WEBHOOK_URL`/`N8N_WEBHOOK_SECRET`
after importing `n8n/workflows/price-alert.json` — see `docs/n8n-setup.md`.

## Knowledge Graph (optional)

A Neo4j projection of the knowledge base's entities, off by default (`NEO4J_ENABLED=false`) and
never the source of truth for anything — it is derived from Postgres (and, for news, from the same
Finnhub ingestion that feeds Qdrant) and can be dropped and rebuilt at any time. Every bean that
touches Neo4j is individually conditional on the flag, so when it's off, no Bolt connection is ever
attempted and nothing else degrades.

```mermaid
graph LR
    Sector((Sector))
    C1[Company: AAPL] -->|IN_SECTOR| Sector
    C2[Company: MSFT] -->|IN_SECTOR| Sector
    N1[NewsArticle] -->|ABOUT| C1
    R1[ResearchNote<br/>ownerId: user] -->|MENTIONS| C1
```

- **Write side** (`GraphSyncService`) — idempotent `MERGE`-only Cypher, hooked into
  `NewsIngestionService` (company/sector, then that company's news) and
  `ResearchAgentOrchestrator` (company + the saved `ResearchNote`, which carries `ownerId` for
  scoping). Every method catches its own failures, so a graph outage can never fail the
  Postgres/Qdrant write it's piggybacking on.
- **Read side** (`GraphQueryService`) — parameterized Cypher only; `limit` and `depth` are clamped
  server-side regardless of what a caller requests, exposed as the `relatedCompanies` and
  `companyNewsGraph` GraphQL queries (resolve to `[]`, not an error, when the flag is off).
- **Backfill** — `POST /api/admin/graph/backfill` (admin role required) rebuilds
  Company/Sector/ResearchNote nodes from Postgres in batches. `NewsArticle` nodes aren't
  backfillable this way (news lives in Qdrant, not a Postgres table) — they repopulate on the next
  news sync.
- **RAG graph expansion** — `KnowledgeBaseService.denseSearchWithGraphExpansion`, gated by its own
  flag (`quantedge.rag.graph-expansion.enabled`, default off) and wired only into the research
  agent's `queryKnowledgeBase` tool. Left off pending a real `rag/eval/EvalRunner` comparison with
  live credentials — see `docs/integration-decisions.md`.

Run it locally with `docker compose --profile local up` (starts a `neo4j` container bound to
`127.0.0.1:7474`/`7687`) and set `NEO4J_ENABLED=true`.

## ML Risk Forecaster (optional)

A LightGBM model forecasts each tracked stock's realized volatility over the next 5 trading days
and labels it LOW / NORMAL / HIGH against the stock's own trailing year. It runs on its own after
every US close; nobody prompts it, and no LLM is involved. Off by default (`ML_ENABLED=false`):
with the flag off no request reaches the ML service, the GraphQL risk queries resolve to
null/empty, and the risk UI hides itself.

Why volatility and not price direction: next-week direction is close to a coin flip from price
history, but volatility clusters, so it can be forecast and checked against strong standard
baselines.

```mermaid
sequenceDiagram
    participant Sched as RiskForecastScheduler<br/>(22:30 UTC Mon-Fri)
    participant Job as RiskForecastJob
    participant Cache as Redis (ChartCache)
    participant TD as Twelve Data
    participant ML as ML service (FastAPI)
    participant DB as PostgreSQL (risk_forecasts)
    participant SSE as per-user SSE stream

    Sched->>Job: run()
    loop each company + SPY
        Job->>Cache: daily bars?
        alt miss
            Job->>TD: time_series (paced, 21 calls max)
        end
    end
    Job->>ML: POST /v1/volatility/predict (bars, X-ML-Key)
    ML-->>Job: forecast, regime probabilities, cut-offs, top drivers
    Job->>DB: upsert one row per company/day/model version
    Job->>SSE: "risk-alert" to every holder whose stock just turned HIGH
    Job->>DB: backfill realized_vol on rows whose 5 days have passed
    Job->>Cache: 66-day correlation snapshot (portfolio VaR)
```

- **Stateless service, backend owns the data.** `ml/` never calls an external API. The backend
  fetches bars cache-first, sends them, and stores the forecasts. The service checks an
  `X-ML-Key` shared secret and returns 503 when none is configured.
- **No train/serve skew.** Training and serving both compute features with
  `ml/quantedge_ml/features.py`. A test changes every later bar and checks that no feature on day
  t moves, so the features can't leak the future.
- **Honest evaluation.** Walk-forward over 17 test years (2010–2026, 84,187 out-of-sample
  predictions) with a 5-day embargo. The model beats HAR-RV, EWMA and persistence on RMSE and
  QLIKE (RMSE 0.490 vs 0.514 for HAR-RV, R² 0.447 vs 0.390). The 3-class regime call is modest
  (macro-F1 0.447, chance ≈ 0.333), and the docs say so. A shuffled-target retrain scores R²
  −0.084, so the model is not learning leakage.
- **Explanations.** LightGBM's built-in TreeSHAP gives exact per-forecast feature contributions;
  the UI shows the top 3 drivers.
- **Portfolio risk.** Forecast volatilities are combined through a 66-day correlation matrix into
  a 1-day 95% VaR. With no correlation snapshot, the card falls back to perfect correlation (the
  conservative case) and says so.
- **Where it shows up.** A risk badge and forecast card on every stock page, a portfolio risk card
  on the dashboard, a "Rank by AI forecast risk" toggle on the watchlist, a `risk-alert` toast,
  and the `/model` page (evaluation, plots and live tracking).
- **Reads, push and the one write** follow the API rules. Reads are GraphQL (`riskForecast`,
  `riskForecastHistory`, `riskRanking`, `portfolioRisk`, `modelCard`), the push is SSE
  (`risk-alert`), and the write is REST (`POST /api/admin/ml/risk-forecasts/run`, admin only,
  `202` when started, `409` if a run is already going, `503` with the flag off).

| Table            | Key columns                                                                                                                                                                    |
| ---------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `risk_forecasts` | `company_id`, `as_of`, `model_version` (unique together), `predicted_vol`, `regime`, `previous_regime`, `prob_low/normal/high`, `drivers` (JSONB), `realized_vol` (backfilled) |

Run it locally with `docker compose --profile ml up -d ml` and start the backend with
`ML_ENABLED=true`, `ML_SERVICE_URL=http://localhost:8001` and the same `ML_SHARED_SECRET`. The
full design, metrics tables and retraining steps are in
[docs/ml-risk-forecaster.md](docs/ml-risk-forecaster.md) and [ml/README.md](ml/README.md).
Forecasts are model output for learning, not investment advice.

## Strategy Backtester (optional)

The `/backtest` page tests a rule-based strategy on one stock's daily history and compares it with
buying and holding SPY over the same window. The simulation runs in the same stateless `ml/`
FastAPI service as the risk forecaster, so it shares its flag: with `ML_ENABLED=false`,
`POST /api/v1/backtests` returns 503 and the page says backtesting is not enabled.

| Strategy       | Rule (long-only, all-in / all-out)                                                      |
| -------------- | --------------------------------------------------------------------------------------- |
| `SMA_CROSS`    | Long while the fast SMA is above the slow SMA                                           |
| `RSI_BAND`     | Buy when Wilder RSI drops below the lower band, sell when it rises above the upper band |
| `BREAKOUT`     | Donchian: buy above the prior N-day high, sell below the prior M-day low                |
| `BUY_AND_HOLD` | Long from the first open: the baseline every strategy should beat                       |

- **No look-ahead.** A signal from day t's close fills at day t+1's open, and a test changes every
  later bar to prove earlier signals and equity don't move. Up to 400 warm-up bars before the
  start date let indicators settle without trading.
- **Realistic costs.** Slippage (default 5 bps) on every fill and an optional commission; SPY is
  run with the same capital and costs.
- **Metrics for both sides.** Total return, CAGR, volatility, Sharpe, Sortino, max drawdown and
  its length, Calmar, trades, win rate, time in market, plus beta and alpha against SPY.
- **Cache-first and audited.** Bars come from the same Redis daily-history entry as the price
  charts and time machine, the ML service never fetches data, and each run is logged as
  `BACKTEST_RUN` in the audit log.
- **API split.** Running one is a REST write (`POST /api/v1/backtests`, which saves the run); the
  history rail and reopening a run are GraphQL reads (`backtestRuns`, `backtestRun`).
- **Strategy specs are tagged unions end to end**: a TypeScript discriminated union, a Java sealed
  interface with Jackson subtypes, and a pydantic discriminated union, each validating the same
  parameter bounds.

| Table           | Key columns                                                                                                          |
| --------------- | -------------------------------------------------------------------------------------------------------------------- |
| `backtest_runs` | `user_id`, `symbol`, `strategy_type`, `strategy_json`, `params_json`, `result_json` (JSONB); newest 50 kept per user |

Full design, metric definitions and limits (survivorship bias, daily bars, one stock at a time)
are in [docs/strategy-backtester.md](docs/strategy-backtester.md). Backtests are simulations on
historical data, not investment advice.

## API Surface

| Style       | Used for | Examples                                                                                                                                                                                                                                                              |
| ----------- | -------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **REST**    | writes   | auth, buy/sell, place/cancel orders, wallet top-up, export PDF/CSV, send chat, trigger research agent, upload attachments, transcribe voice, import a holdings screenshot, create/update/delete alerts, run a backtest, admin graph backfill, admin risk-forecast run |
| **GraphQL** | reads    | company list/detail, portfolio, watchlist, transactions, dashboard, orders, audit log, comparison, time machine, chat history, research notes, alerts, related companies, company news graph, risk forecasts, portfolio risk, model card, backtest runs               |
| **SSE**     | push     | per-user stream `GET /api/orders/stream` (`order-fill`, `alert-fired`, `risk-alert` events), research agent reasoning trace (`GET /api/v1/agent/trace/{sessionId}`)                                                                                                   |

In numbers: 34 REST endpoints across 17 controllers and 26 GraphQL queries (no mutations, since
every write is REST). Every endpoint, with its auth rule, is listed in
[docs/api-contract.md](docs/api-contract.md).

Kafka is internal only — it carries order-matching events between the backend's own producer and
consumer and is never exposed to the frontend.

## Getting Started

### Prerequisites

- **Java 21**
- **Node.js 20+**
- **Docker & Docker Compose** (for local Postgres, Redis, ZooKeeper, and Kafka)
- **Python 3.11** — only to retrain the ML model or run its tests outside Docker

### 1. Start Infrastructure Services

```bash
docker compose --profile local up -d
```

Spins up PostgreSQL, Redis (via a Serverless-Redis-HTTP sidecar), ZooKeeper, and Kafka, plus the
optional add-ons (n8n, Neo4j and the ML service), which sit idle until their flags are turned on.
`docker compose --profile ml up -d ml` starts just the ML service.

### 2. Configure Environment

Create a `.env` file in the repo root (use `.env.example` as a template):

| Concern                    | Variables                                                                                                                                    |
| -------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| Database                   | `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`                                                                                     |
| Redis (Upstash/local)      | `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN`                                                                                         |
| External market data       | `FINNHUB_API_KEY`, `TWELVE_DATA_API_KEY`, `ALPHA_VANTAGE_API_KEY`                                                                            |
| Kafka (hosted only)        | `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_USERNAME`, `KAFKA_SASL_PASSWORD`                                           |
| LLM                        | `GROQ_API_KEY` (Groq, via Spring AI's OpenAI-compatible client — see [AI / Agentic Architecture](#ai--agentic-architecture))                 |
| Multimodal agents          | `MULTIMODAL_ENABLED` (default `true`), `GROQ_VISION_MODEL` (default `qwen/qwen3.8-27b`), `GROQ_STT_MODEL` (default `whisper-large-v3-turbo`) |
| Vector store               | `QDRANT_URL`, `QDRANT_API_KEY`                                                                                                               |
| Auth                       | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `JWT_ACCESS_SECRET`, `JWT_REFRESH_SECRET`                                                        |
| Wallet top-up (Razorpay)   | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` (optional, see below)                                                    |
| Price alerts (optional)    | `N8N_ENABLED` (default `false`), `N8N_WEBHOOK_URL`, `N8N_WEBHOOK_SECRET`                                                                     |
| Knowledge graph (optional) | `NEO4J_ENABLED` (default `false`), `NEO4J_URI`, `NEO4J_USERNAME`, `NEO4J_PASSWORD`                                                           |
| ML risk (optional)         | `ML_ENABLED` (default `false`), `ML_SERVICE_URL`, `ML_SHARED_SECRET`, `ML_TIMEOUT_MS`, `ML_RISK_CRON`                                        |
| Hosting / cookies          | `FRONTEND_URL`, `COOKIE_SECURE`, `COOKIE_SAMESITE`, `PORT`, `DB_POOL_SIZE`, `JAVA_OPTS`                                                      |

Leave `DATABASE_*`, `UPSTASH_REDIS_*`, and `KAFKA_*` unset to use `docker-compose`'s `local`
profile defaults instead of hosted services. `RAZORPAY_WEBHOOK_SECRET` requires a public HTTPS URL
for Razorpay to call — without it, the webhook endpoint refuses requests (503) but the primary
verify-payment flow (see [wallet top-up flow](#4-wallet-top-up-razorpay-checkout-test-mode)) still
works standalone. Leave `N8N_ENABLED` unset/`false` to run without alert notifications — alerts
still fire and push SSE updates either way; see [Price Alerts](#price-alerts-optional). Leave
`NEO4J_ENABLED` unset/`false` to run without the knowledge graph entirely — see
[Knowledge Graph](#knowledge-graph-optional). Leave `ML_ENABLED` unset/`false` to run without risk
forecasts — see [ML Risk Forecaster](#ml-risk-forecaster-optional).

### 3. Repo Layout

```
/backend    → Spring Boot 4 (Java 21), Maven — REST + GraphQL API, Kafka producer/consumer,
              Flyway migrations, Spring AI (Groq) chat + multi-agent research desk
/frontend   → Next.js 16 (App Router, TypeScript, Tailwind) — see frontend/README.md
/ml         → Python 3.11 FastAPI: LightGBM risk forecaster, backtest engine, training code and
              committed artifacts
/n8n        → importable price-alert workflow (see docs/n8n-setup.md)
/nginx      → single-origin reverse proxy config (see docs/nginx.md)
/docs       → design and operations docs (index: docs/README.md)
/wiki       → interview study kit about the project
docker-compose.yml at root — Postgres, Redis (+ Upstash-REST shim), ZooKeeper, Kafka, n8n, Neo4j,
                             ML service, backend, frontend, nginx
render.yaml at root — Render Blueprint for the backend, frontend and ML services
```

### 4. Run the Application

**Quick start** — launches frontend and backend together, each in its own terminal window:

```bash
# Windows
start.bat
```

```bash
# macOS / Linux
./start.sh
```

**Manual startup:**

```bash
# Backend — available at http://localhost:8080
cd backend
./mvnw spring-boot:run
```

```bash
# Frontend — available at http://localhost:3000
cd frontend
npm install
npm run dev
```

**Whole stack through one URL** — runs everything, including the nginx reverse proxy, in Docker:

```bash
docker compose --profile local up --build   # app at http://localhost
```

See [docs/docker.md](docs/docker.md) and [docs/nginx.md](docs/nginx.md).

## Deployment

QuantEdge runs as two stateless containers (Spring Boot backend, Next.js frontend) plus external
managed services: Neon (Postgres), Upstash (Redis), Aiven (Kafka), Groq, and Qdrant. The optional
ML service is a third stateless container (`quantedge-ml` in `render.yaml`, free plan, since the
backend calls it only once per weekday); `render.yaml` generates its `ML_SHARED_SECRET` and hands
it to the backend. Price-alert
notifications (`N8N_ENABLED`) point at n8n Cloud or a self-hosted n8n instance, and the optional
knowledge graph (`NEO4J_ENABLED`) points at an external Neo4j instance (AuraDB Free for a managed
option) — neither is a service in `render.yaml`, since Render's web services use ephemeral disks
that don't suit either's default persistence. See `docs/n8n-setup.md` and
`docs/integration-decisions.md`.

| Target                                       | How                                                                              | Guide                            |
| -------------------------------------------- | -------------------------------------------------------------------------------- | -------------------------------- |
| Render                                       | Import `render.yaml` as a Blueprint; set the service URLs after the first deploy | [docs/deploy.md](docs/deploy.md) |
| Any Docker host (Railway, Fly.io, Cloud Run) | Build `backend/` and `frontend/`; the images honour `$PORT`                      | [docs/deploy.md](docs/deploy.md) |
| One VPS                                      | Docker Compose with the bundled nginx proxy                                      | [docs/nginx.md](docs/nginx.md)   |

On split hosts the frontend proxies `/api` and `/graphql` to the backend so the refresh cookie stays
first-party; SSE and Google sign-in connect directly to the backend. Both are explained in the
deployment guide, along with the one Google redirect URI you must register.

## Testing

| Layer                  | Command                                            | Notes                                                                                                                                                                                                                                                                                                                    |
| ---------------------- | -------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **Backend**            | `cd backend && ./mvnw test`                        | Runs against the `test`-scoped H2 profile (`application.properties` in `src/test/resources`) — no live Postgres needed. Used by the pre-push Lefthook hook.                                                                                                                                                              |
| **Backend (coverage)** | `./mvnw verify`                                    | Runs Jacoco; `verify` fails the build below the line-coverage floor configured in `backend/pom.xml` (currently 40%, target 80% per the Phase 6 plan). Full-schema integration coverage against real Postgres (and, for the knowledge graph, a real Neo4j via the Testcontainers `neo4j` module) runs via Testcontainers. |
| **Frontend**           | `cd frontend && npm run lint && npm run typecheck` | ESLint (`frontend/eslint.config.mjs`) + Prettier (`frontend/.prettierrc.json`), then `tsc --noEmit`.                                                                                                                                                                                                                     |
| **ML service**         | `cd ml && python -m pytest -q tests`               | API tests (key check, 503 without a secret, predict contract, model card), feature tests (no lookahead, target definition) and backtest tests (no look-ahead, costs, strategy signals, metrics). Needs `requirements-dev.txt`; see [ml/README.md](ml/README.md).                                                         |

Git hooks (Lefthook, `lefthook.yml`) run Prettier/ESLint/Spotless on commit and the fast backend
test suite plus frontend lint and typecheck on push; commit messages are checked against
`commitlint.config.js` (`@commitlint/config-conventional` with a required scope from a fixed list,
see CLAUDE.md). See `.claude/skills/setup/SKILL.md` for first-time hook installation.

## Documentation

| Doc                                                            | What's in it                                                                      |
| -------------------------------------------------------------- | --------------------------------------------------------------------------------- |
| [docs/README.md](docs/README.md)                               | Index of every doc in the repo                                                    |
| [docs/api-contract.md](docs/api-contract.md)                   | Every REST endpoint, GraphQL query and SSE event, plus detailed feature contracts |
| [docs/deploy.md](docs/deploy.md)                               | Render and other split-host deploys                                               |
| [docs/docker.md](docs/docker.md)                               | Local Docker Compose stack and profiles                                           |
| [docs/nginx.md](docs/nginx.md)                                 | Single-origin reverse proxy                                                       |
| [docs/n8n-setup.md](docs/n8n-setup.md)                         | Price-alert notification workflow                                                 |
| [docs/integration-decisions.md](docs/integration-decisions.md) | Design decisions for n8n, Neo4j and the multimodal agents                         |
| [docs/ml-risk-forecaster.md](docs/ml-risk-forecaster.md)       | ML risk forecaster design and evaluation                                          |
| [docs/strategy-backtester.md](docs/strategy-backtester.md)     | Strategy backtester design, metrics and limits                                    |
| [frontend/README.md](frontend/README.md)                       | Frontend routes, structure and scripts                                            |
| [ml/README.md](ml/README.md)                                   | Retraining and running the ML service                                             |
| [wiki/README.md](wiki/README.md)                               | Interview study kit                                                               |

QuantEdge is a simulated trading platform for learning. No real money or real orders are involved,
and nothing in it is investment advice.

# API Contract

Per CLAUDE.md's API Design Rules: **REST** for writes, **GraphQL** for reads, **SSE** for push.
Kafka is internal only — the frontend never touches it.

The [catalogue](#endpoint-catalogue) lists every endpoint the backend exposes. After it, the Phase 4
features document their contracts in detail, each in its own section. Only edit the section for
the feature you are building, and add new endpoints to the catalogue in the same commit.

## Endpoint catalogue

34 REST endpoints across 17 controllers (two of them SSE streams) and 26 GraphQL queries. There
are no GraphQL mutations, because every write is REST.

**Auth.** Unless a row says _public_, a request needs `Authorization: Bearer <access token>`. The
two SSE streams also accept the token as a `?token=` query parameter, because `EventSource` can't
set headers. _Admin_ means the caller must also have the `ADMIN` role, which the controller
checks. Otherwise the response is 403.

### REST: auth (`AuthController`)

| Method | Path                        | Auth   | Purpose                                                                 |
| ------ | --------------------------- | ------ | ----------------------------------------------------------------------- |
| POST   | `/api/auth/register`        | public | Create an email/password account                                        |
| POST   | `/api/auth/login`           | public | Returns an access token and sets the `SameSite=Lax` refresh cookie      |
| POST   | `/api/auth/refresh`         | public | Rotates the refresh cookie and returns a new access token               |
| POST   | `/api/auth/logout`          | public | Revokes the refresh token and clears the cookie                         |
| POST   | `/api/auth/oauth2/callback` | public | Exchanges the one-time code from the Google sign-in redirect for tokens |
| GET    | `/api/auth/me`              | JWT    | The signed-in user. The one REST read, used to bootstrap the session    |

Google sign-in itself starts at `/oauth2/authorization/google` and returns to
`/login/oauth2/code/google`, both handled by Spring Security on the backend host.

### REST: trading and portfolio

| Method | Path                                  | Controller                  | Purpose                                                                           |
| ------ | ------------------------------------- | --------------------------- | --------------------------------------------------------------------------------- |
| POST   | `/api/orders/buy`                     | `OrderController`           | Market buy, filled immediately                                                    |
| POST   | `/api/orders/sell`                    | `OrderController`           | Market sell, filled immediately                                                   |
| POST   | `/api/orders`                         | `OrderController`           | Book a limit / stop-loss / stop-limit order for the matching engine               |
| POST   | `/api/orders/{orderId}/cancel`        | `OrderController`           | Cancel an open order                                                              |
| POST   | `/api/watchlist/{symbol}`             | `WatchlistController`       | Add to the watchlist                                                              |
| DELETE | `/api/watchlist/{symbol}`             | `WatchlistController`       | Remove from the watchlist                                                         |
| POST   | `/api/alerts`                         | `AlertController`           | Create an alert: price above/below, daily % move, or RSI(14) cross                |
| PUT    | `/api/alerts/{alertId}`               | `AlertController`           | Update an alert                                                                   |
| DELETE | `/api/alerts/{alertId}`               | `AlertController`           | Delete an alert                                                                   |
| POST   | `/api/exports/portfolio-pdf`          | `ExportController`          | Holdings report, see [Export Reports](#export-reports-phase-4)                    |
| POST   | `/api/exports/trade-history-csv`      | `ExportController`          | Every fill as CSV                                                                 |
| POST   | `/api/exports/tax-pnl-pdf`            | `ExportController`          | Realized gains/losses report                                                      |
| POST   | `/api/v1/portfolio/import-screenshot` | `PortfolioImportController` | Multipart. Reads a broker holdings screenshot into suggestions only, never orders |

### REST: wallet (Razorpay Test Mode)

| Method | Path                           | Auth                       | Purpose                                                                       |
| ------ | ------------------------------ | -------------------------- | ----------------------------------------------------------------------------- |
| POST   | `/api/wallet/checkout-session` | JWT                        | Creates a Razorpay Order server-side for the Checkout.js modal                |
| POST   | `/api/wallet/verify-payment`   | JWT                        | Verifies the HMAC-SHA256 payment signature, then credits the virtual balance  |
| POST   | `/api/webhooks/razorpay`       | public, signature-verified | `payment.captured` backup, idempotent. 503 if `RAZORPAY_WEBHOOK_SECRET` unset |

### REST: AI

| Method | Path                                 | Controller                | Purpose                                                                                                                                                                                             |
| ------ | ------------------------------------ | ------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| POST   | `/api/v1/chat`                       | `ChatController`          | One chat turn with the tool-calling assistant                                                                                                                                                       |
| DELETE | `/api/v1/chat`                       | `ChatController`          | Clear chat history and drop any staged trade (204)                                                                                                                                                  |
| POST   | `/api/v1/chat/pending-order/confirm` | `PendingOrderController`  | Execute the staged trade. Only the user's Accept click calls this                                                                                                                                   |
| POST   | `/api/v1/chat/pending-order/cancel`  | `PendingOrderController`  | Discard the staged trade                                                                                                                                                                            |
| POST   | `/api/v1/agent/research/{symbol}`    | `ResearchAgentController` | Start a research run. Optional body `{objective, attachmentIds}`. Returns `{sessionId}` at once; the run continues in the background                                                                |
| POST   | `/api/v1/attachments`                | `AttachmentController`    | Multipart upload of a chart image or PDF, sanitized and stored                                                                                                                                      |
| POST   | `/api/v1/voice/transcribe`           | `VoiceController`         | Multipart audio to text with Whisper. Audio is never stored                                                                                                                                         |
| POST   | `/api/v1/backtests`                  | `BacktestController`      | Run a strategy backtest and save it (newest 50 kept). 400 invalid input, 404 unknown symbol, 502 ML/data failure, 503 when `ML_ENABLED=false`. See [strategy-backtester.md](strategy-backtester.md) |

The attachment, voice and screenshot-import endpoints return 503 when `MULTIMODAL_ENABLED=false`.
nginx allows them 12 MB bodies; every other route keeps the 1 MB default.

### REST: admin

| Method | Path                               | Controller                | Purpose                                                                                      |
| ------ | ---------------------------------- | ------------------------- | -------------------------------------------------------------------------------------------- |
| POST   | `/api/admin/graph/backfill`        | `GraphBackfillController` | Rebuild Neo4j Company/Sector/ResearchNote nodes from Postgres (`NEO4J_ENABLED`)              |
| POST   | `/api/admin/ml/risk-forecasts/run` | `MlAdminController`       | Start a risk-forecast run now: 202 started, 409 already running, 503 when `ML_ENABLED=false` |

### SSE

| Path                                  | Controller                | Events                                                                                                                                                                                                                                                                                      |
| ------------------------------------- | ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GET /api/orders/stream`              | `OrderStreamController`   | One stream per user: `order-fill` (a booked order filled), `alert-fired` (one of the user's alerts triggered; carries `observedValue`), `risk-alert` (a held stock's forecast regime turned HIGH)                                                                                           |
| `GET /api/v1/agent/trace/{sessionId}` | `ResearchAgentController` | Research run trace: `planning`, `plan`, `tool_call`, `observation`, `replan`, `validate`, `awaiting_approval`, `final`, `saving_report`, `complete`, `error`, plus `handoff`, `specialist_start`, `specialist_result`, `verification` from the agent team. Only the run's owner may connect |

### GraphQL queries (`POST /graphql`)

All require a JWT and return only the caller's own data where the data is per-user. The schema is
`backend/src/main/resources/graphql/schema.graphqls`.

| Area               | Queries                                                                                                                                       |
| ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------- |
| Market data        | `companies`, `company(symbol)`, `stockDetail(symbol, interval, outputSize)`, `stockComparison(symbols, …)`                                    |
| Portfolio          | `dashboard`, `portfolio`, `watchlist`, `portfolioTimeMachine(asOfDate)`, `walletTransactions`                                                 |
| Orders             | `openOrders`, `filledOrders`, `orderHistory`                                                                                                  |
| Activity           | `activityTimeline(action, entityType, startDate, endDate, page, size)`                                                                        |
| AI                 | `chatHistory`, `pendingOrder`, `researchNotes(symbol)`                                                                                        |
| Price alerts       | `alerts`                                                                                                                                      |
| Knowledge graph    | `relatedCompanies(symbol, depth, limit)`, `companyNewsGraph(symbol, limit)` — `[]` when `NEO4J_ENABLED=false`                                 |
| ML risk forecaster | `riskForecast(symbol)`, `riskForecastHistory(symbol, days)`, `riskRanking`, `portfolioRisk`, `modelCard` — null/empty when `ML_ENABLED=false` |
| Backtester         | `backtestRuns(limit)` (newest first, default 20), `backtestRun(id)` — the caller's own runs only                                              |

The backend also calls the internal ML service (never the browser): `POST /v1/volatility/predict`,
`GET /v1/model/card` and `POST /v1/backtest/run`, each with the `X-ML-Key` shared secret. See
[../ml/README.md](../ml/README.md).

### Health

`/actuator/health` (with `/liveness` and `/readiness` groups) is public. See
[docker.md](docker.md#health-checks).

## Audit Log

Owner: `phase-4/audit-log-aop`

### GraphQL

```graphql
type AuditLogEntry {
  id: ID!
  action: String!
  entityType: String!
  entityId: String
  details: String
  ipAddress: String
  createdAt: String!
}

type AuditLogPage {
  content: [AuditLogEntry!]!
  totalElements: Int!
  totalPages: Int!
  page: Int!
  size: Int!
}

type Query {
  activityTimeline(
    action: String
    entityType: String
    startDate: String
    endDate: String
    page: Int = 0
    size: Int = 20
  ): AuditLogPage!
}
```

`activityTimeline` returns the authenticated user's own audit trail, newest first.

- `action` / `entityType` — exact-match filters (e.g. `BUY`, `SELL`, `PLACE_ORDER`,
  `CANCEL_ORDER`, `WATCHLIST_ADD`, `WATCHLIST_REMOVE`; `ORDER`, `WATCHLIST`).
- `startDate` / `endDate` — ISO-8601 instants (e.g. `2026-08-01T00:00:00Z`), inclusive.
- `details` is a JSON string of the audited method's non-user arguments; render it, don't dump it raw.

### Side effect (no REST/GraphQL surface)

State-changing actions (buy/sell, place/cancel order, watchlist add/remove) are annotated
`@Auditable` in the service layer. `AuditAspect` (Spring AOP) writes one `audit_logs` row per
successful call automatically — no endpoint triggers this directly.

## Stock Comparison

### `stockComparison` — GraphQL query (read)

Compares 2–3 stocks side by side: aligned fundamentals plus a shared-axis price history for the
normalized overlay chart.

```graphql
stockComparison(
  symbols: [String!]!
  interval: String = "1day"
  outputSize: Int = 90
): StockComparison!
```

**Arguments**

| Argument     | Type         | Required | Notes                                                                                   |
| ------------ | ------------ | -------- | --------------------------------------------------------------------------------------- |
| `symbols`    | `[String!]!` | yes      | 2–3 symbols. Trimmed, upper-cased and de-duplicated server-side before the count check. |
| `interval`   | `String`     | no       | Twelve Data interval (`5min`, `1h`, `1day`, `1week`). Defaults to `1day`.               |
| `outputSize` | `Int`        | no       | Bars requested per symbol. Defaults to `90`.                                            |

**Types**

```graphql
type StockComparison {
  entries: [ComparisonEntry!]!
}

type ComparisonEntry {
  company: Company!
  quote: Quote!
  fundamentals: Fundamentals!
  candles: [Candle!]!
}

type Fundamentals {
  marketCap: Float
  peRatio: Float
  fiftyTwoWeekHigh: Float
  fiftyTwoWeekLow: Float
}
```

`Company`, `Quote` and `Candle` are the existing Phase 2 types — unchanged.

**Guarantees**

- `entries` preserves the order the symbols were requested in — one entry per symbol.
- Every entry's `candles` share an identical datetime axis: same length, same datetimes, sorted
  oldest-first. The backend intersects the per-symbol series, so a bar one symbol is missing (a
  halt, a later listing date, a provider gap) is dropped from all of them rather than silently
  shifting one series against the others. If the stocks share no bars, every `candles` list is
  empty.
- All four `Fundamentals` fields are nullable. The comparison table renders the same rows for every
  stock, so a metric the provider has no data for is `null` (rendered as an em dash), never `0`.

**Errors**

| Condition                                    | Error                                     |
| -------------------------------------------- | ----------------------------------------- |
| Fewer than 2 or more than 3 distinct symbols | `InvalidComparisonRequestException` (400) |
| A symbol is not in the `companies` table     | `CompanyNotFoundException` (404)          |

**Caching / rate limits**

Cache-first, reusing the Phase 2 read paths. A warm cache serves a comparison with **zero** external
calls. On a cold cache the cost is exactly one call per symbol per upstream:

| Data                          | Cache               | TTL    | Source on miss             |
| ----------------------------- | ------------------- | ------ | -------------------------- |
| Quote                         | `PriceCache`        | 15 min | Finnhub `/quote`           |
| Candles                       | `ChartCache`        | 60 min | Twelve Data `/time_series` |
| Market cap, P/E, 52w high/low | `FundamentalsCache` | 24 h   | Finnhub `/stock/metric`    |

Company reference data comes from Postgres and never hits an external API.

## Portfolio Time Machine (Phase 4)

Pure read, reconstructed from `order_executions` (there is no separate `transactions` table —
see the Dashboard section's note). No new schema.

```graphql
type TimeMachineHolding {
  company: Company!
  quantity: Int!
  averageCost: Float!
  priceAtDate: Float!
  marketValue: Float!
  gainLoss: Float!
  gainLossPercent: Float!
}

type TimeMachineDecision {
  symbol: String!
  quantity: Int!
  buyPrice: Float!
  sellPrice: Float!
  executedAt: String!
  realizedGainPercent: Float!
}

type TimeMachineResult {
  asOfDate: String!
  cashBalance: Float!
  holdings: [TimeMachineHolding!]!
  totalMarketValue: Float!
  totalAccountValue: Float!
  bestDecisions: [TimeMachineDecision!]!
  worstDecisions: [TimeMachineDecision!]!
}

type Query {
  portfolioTimeMachine(asOfDate: String!): TimeMachineResult!
}
```

- `asOfDate` is an ISO date (`yyyy-MM-dd`); `400` (`InvalidTimeMachineRequestException`) if it
  isn't parseable or is in the future.
- `holdings` / `cashBalance` are computed by replaying every `OrderExecution` up to and including
  `asOfDate` (`TransactionReplayer`), using the same weighted-average-cost math as the live
  portfolio (`TradeExecutionService`) — no separate FIFO-lot bookkeeping. `cashBalance` starts
  from the fixed `$10,000.00` new-user default (there is no deposit/withdrawal feature, so every
  user's starting cash is that constant) and applies each historical buy/sell's cash delta.
- `priceAtDate` is the closing price on `asOfDate` (or the most recent prior trading day),
  resolved cache-first via `HistoricalPriceService` / Twelve Data `time_series` — separate Redis
  cache slot (`chart:{symbol}:1day-history`, 24h TTL) from the short recent-window chart cache
  `StockDetailService` uses, since this lookup needs much deeper history.
- **Best/worst decision metric — realized gain % per closed lot**: for each SELL execution up to
  `asOfDate`, `realizedGainPercent = (sellPrice − averageCostAtSale) / averageCostAtSale × 100`,
  where `averageCostAtSale` is the position's running weighted-average cost immediately before
  that sale. Only SELL executions produce a ranked entry — open (unsold) positions have no
  realized outcome yet. `bestDecisions` / `worstDecisions` are each the top 5 by this metric,
  descending / ascending.

## Export Reports (Phase 4)

`ExportController` (`/api/exports`). Generation and download are one REST call — each endpoint
renders the file and returns it directly in the response body (no separate polling/download
step), per CLAUDE.md's rule that exports are a write, not a GraphQL read. Every generated file is
also persisted to disk under `export.base-path`/`{userId}` (local filesystem only, no cloud
storage — see `ExportFileStorage`).

**`POST /api/exports/portfolio-pdf`** — current holdings + valuation, using the same data
`DashboardService.getPortfolioSummary` serves to the portfolio page (so the PDF never disagrees
with what's on screen). Returns `200` with `Content-Type: application/pdf` and
`Content-Disposition: attachment; filename="portfolio-report.pdf"`.

**`POST /api/exports/trade-history-csv`** — every fill (buy or sell) for the caller, oldest
first. Columns: `Date, Symbol, Side, Quantity, Price, Total`. Returns `200` with
`Content-Type: text/csv` and `Content-Disposition: attachment; filename="trade-history.csv"`.

**`POST /api/exports/tax-pnl-pdf`** — realized gains/losses report (all-time). Lot-matching
method is **average cost**, matching `Portfolio.averageCost` exactly: each SELL execution's
realized gain is `(salePrice - averageCostAtTimeOfSale) * quantity`, where the average cost is
replayed chronologically through every prior execution using the same weighted-average formula
`TradeExecutionService.applyBuyToPortfolio` uses (scale 2, HALF_UP), and is left unchanged by
sells (a full sell followed by a new buy starts a fresh average). See `PnlCalculationService`.
Returns `200` with `Content-Type: application/pdf` and
`Content-Disposition: attachment; filename="tax-pnl-report.pdf"`.

All three require auth (`anyRequest().authenticated()`, no new `permitAll` added) and return
`500` (`ReportGenerationException`) if PDF/CSV rendering or the disk write fails.

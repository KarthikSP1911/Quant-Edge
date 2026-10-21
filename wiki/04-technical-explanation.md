# 04 – Technical Explanation

> Prev: [05-non-technical-explanation.md](05-non-technical-explanation.md) · Next: [07-project-pitch.md](07-project-pitch.md) · Diagrams: [03-architecture.md](03-architecture.md)

All paths are relative to the repo root. Backend package root: `backend/src/main/java/com/quantedge/backend/` (shortened to `…/`).

---

## Module 1 – Authentication & security

**Files:** `…/security/SecurityConfig.java`, `JwtAuthFilter.java`, `JwtService.java`, `RefreshTokenService.java`, `OAuth2SuccessHandler.java`, `CustomOAuth2UserService.java`, `LoginRateLimiter.java`, `service/AuthService.java`, `controller/AuthController.java`; frontend `src/lib/auth/*`, `src/lib/api/client.ts`.

### How it works

1. `SecurityConfig` makes the API **stateless** (`SessionCreationPolicy.STATELESS`), disables CSRF (no cookie-based auth for API calls – the access token is in a header), whitelists `/api/auth/*`, the Razorpay webhook and health endpoints; everything else `authenticated()`.
2. `JwtAuthFilter` (a `OncePerRequestFilter`) reads `Authorization: Bearer …`, verifies the signature, loads the `User` from the DB and puts it in the `SecurityContext`. Controllers then use `@AuthenticationPrincipal User user`.
3. **Two different secrets** for access and refresh tokens (`jwt.access-secret`, `jwt.refresh-secret`), so a refresh token can't be used as an access token.
4. Access token = **15 min**, refresh token = **7 days** (`application.properties`).
5. Refresh token is sent as **httpOnly cookie**, path `/api/auth`, `SameSite` + `Secure` configurable (`AuthController.setRefreshCookie`). JS can't read it → XSS can't steal it.
6. **Rotation + reuse detection** (`RefreshTokenService.consume`):

```java
if (record.isRevoked()) {
    refreshTokenRepository.revokeAllForUser(record.getUserId());
    throw new InvalidTokenException("Refresh token reuse detected; all sessions revoked");
}
...
record.setRevoked(true);          // single-use: mark consumed
```

Only a **SHA-256 hash** of the refresh token is stored (`refresh_tokens.token_hash`), so a DB leak doesn't leak usable tokens. 7. **Brute-force guard:** `LoginRateLimiter` – 5 failures → 15 min lock per email (in-memory map; the class comment itself says move to Redis for multi-instance). 8. **Google OAuth2:** `CustomOAuth2UserService` rejects unverified Google emails. `OAuth2SuccessHandler` creates/links the user and redirects to the frontend with a **one-time code** (not tokens in the URL). It also fixes a **pre-account-hijack**: if an unverified LOCAL account with that email exists, its password hash is wiped and the account is marked verified. 9. **SSE exception:** browsers' `EventSource` can't send headers, so `JwtAuthFilter` accepts `?token=` **only** on `/api/orders/stream` and `/api/v1/agent/trace/`.

### Frontend side

`src/lib/api/client.ts` → on a 401, calls `refreshTokenOnce()` (`src/lib/auth/refresh.ts`) and retries once. The refresh function is **single-flight** (a shared `refreshPromise`) so parallel 401s trigger only one refresh. Access token is stored in `localStorage` (`src/lib/auth/tokens.ts`).

### Error handling

`exception/GlobalExceptionHandler.java` (`@RestControllerAdvice`) maps `ApiException` → its status with `{ "error": msg }`, validation errors → 400 field map, `AuthenticationException` → 401 generic message ("Invalid email or password" – doesn't reveal which part was wrong), anything else → 500 with a generic message (details only in logs).

---

## Module 2 – Market data & cache-first layer

**Files:** `…/external/FinnhubClient.java`, `TwelveDataClient.java`, `AlphaVantageClient.java`, `…/cache/*Cache.java`, `RedisCacheClient.java`, `service/QuoteService.java`, `scheduler/PriceSyncScheduler.java`.

- **Cache-aside** in `QuoteService`:

```java
return priceCache.get(symbol, FinnhubQuoteResponse.class).orElseGet(() -> {
    FinnhubQuoteResponse fetched = finnhubClient.getQuote(symbol);
    priceCache.put(symbol, fetched);
    return fetched;
});
```

- **TTLs:** prices 15 min, news 1 h, profiles/indicators/fundamentals 24 h (constants in each `*Cache` class).
- **Rate limits are hard constraints** (CLAUDE.md): `PriceSyncScheduler` sleeps `price-sync.inter-call-delay-ms=1100` between symbols to stay under Finnhub's 60/min.
- **Fail-soft cache:** `RedisCacheClient` catches `RestClientException` and returns `Optional.empty()` → a Redis outage becomes a cache miss, not a 500.
- Redis is accessed via **Upstash REST**, so locally Compose runs a `redis-http` shim (`docker-compose.yml`).

---

## Module 3 – Orders, matching engine, Kafka

**Files:** `…/service/OrderService.java`, `TradeExecutionService.java`, `OrderMatcherService.java`, `OrderTriggerEvaluator.java`, `…/kafka/**`, `…/sse/OrderSseRegistry.java`, `scheduler/OrderExpiryScheduler.java`.

### Market orders (synchronous)

`OrderService.buy/sell` → get cached quote → `TradeExecutionService.applyFill` (balance + portfolio) → save `Order(FILLED)` + `OrderExecution`. Annotated `@Transactional` + `@Auditable`.

### Limit / stop orders (asynchronous)

`OrderService.placeOrder` only **books** the order as `OPEN` (with `idempotency_key` UUID; `DAY` orders get an `expires_at` of end of day UTC). Matching happens later:

1. `PriceSyncScheduler` (every 15 min) → `StockPriceProducer.publish` → topic `stock-prices` (key = symbol).
2. `OrderMatcherConsumer.onPriceEvent` → `OrderMatcherService.matchSymbol` → `ack.acknowledge()` (**manual ack**, `enable-auto-commit=false`).
3. `OrderTriggerEvaluator` (pure function, easy to unit test): limit buy fires at `price <= limit`; limit sell at `price >= limit`; stop-loss fires on cross and fills at market; stop-limit on cross converts to a resting LIMIT.
4. `attemptFill` is `@Transactional` and starts with `orderRepository.findWithLockById` (**`PESSIMISTIC_WRITE`**) and **re-checks `status == OPEN`** – so a redelivered price event is a no-op (idempotent).
5. `TradeExecutionService.fillExistingOrder` does balance + portfolio + order status + `OrderExecution` insert in **one transaction**.
6. `TradeExecutedProducer.publishAfterCommit` registers a `TransactionSynchronization.afterCommit` hook so the `executed-trades` event is only sent **after** the DB commit (no phantom events for rolled-back fills).
7. `TradeExecutedConsumer` → `OrderSseRegistry.sendToUser(userId, "order-fill", …)` → browser toast.

### Concurrency design (good interview material)

`OrderMatcherService.matchOpenOrders` groups open orders **by user**; different users run in parallel on **virtual threads**, one user's orders run **sequentially**:

```java
try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) { ... }
```

Why: the row lock covers only the _order_ row, not the user's balance/portfolio rows, so two fills for one user in parallel could lose a balance update (commit `f2235ba`).

**Self-invocation gotcha:** `@Transactional` doesn't apply when a method calls another method of the same class via `this`. So `OrderMatcherService` gets its own proxy through `ObjectProvider<OrderMatcherService> self` (commit `36ea2b1` fixed a `BeanCurrentlyInCreationException` from the earlier `@Lazy` self-injection).

---

## Module 4 – Audit log with AOP

**Files:** `…/aop/Auditable.java`, `AuditAspect.java`.
Annotate a service method: `@Auditable(action = "BUY", entityType = "ORDER", entityId = "#result.id()")`. The `@Around` advice runs the method, then evaluates the **SpEL** `entityId` against `#result`, serialises the arguments (skipping the `User`), reads the IP from `RequestContextHolder`, saves an `AuditLog`. A failure to write the audit is logged, not rethrown (business action isn't broken by logging). Exceptions in the method skip auditing.
Wallet top-up writes its own audit row because the webhook has no `SecurityContext` (comment in `WalletService`).

---

## Module 5 – GraphQL reads

**Files:** `backend/src/main/resources/graphql/schema.graphqls`, `…/resolver/*Resolver.java`.
Example (`PortfolioResolver`): `@QueryMapping public PortfolioSummaryResponse portfolio(@AuthenticationPrincipal User user)`. 16 queries (companies, stockDetail, dashboard, portfolio, orders, activityTimeline, stockComparison, portfolioTimeMachine, chatHistory, pendingOrder, researchNotes, walletTransactions…). Frontend helpers live in `frontend/src/lib/graphql/`, wrapped by React Query hooks in `src/hooks/`.
Why GraphQL for reads: the dashboard needs positions + quotes + watchlist in one trip; the UI picks fields.

---

## Module 6 – Wallet (Razorpay Test Mode)

**Files:** `…/service/WalletService.java`, `controller/WalletController.java`, `controller/RazorpayWebhookController.java`, `external/RazorpayOrderClientImpl.java`; frontend `components/wallet/TopUpForm.tsx`, `lib/razorpay/loadRazorpayScript.ts`.

Flow: `POST /api/wallet/checkout-session` creates a Razorpay Order server-side + a `PENDING` `wallet_transactions` row → frontend opens Checkout.js → on success it posts `order_id, payment_id, signature` to `/api/wallet/verify-payment` → server verifies **HMAC-SHA256** (`Utils.verifyPaymentSignature`) → `creditWallet`.
**Idempotency:** `walletTransactionRepository.markCompletedIfPending(...)` updates `PENDING → COMPLETED`; if 0 rows updated, nothing is credited. So the browser path and the webhook can race safely. Rate: $1 = 10 credits (`quantedge.wallet.exchange-rate`). Webhook refuses (503) when no secret is configured instead of skipping verification.

---

## Module 7 – AI chat assistant

**Files:** `…/service/ChatService.java`, `config/ChatTools.java`, `config/GenAIConfig.java`, `ReasoningContentStrippingAdvisor.java`, `service/PendingOrderService.java`, `controller/PendingOrderController.java`.

- `ChatService.chat`: loads the last 50 messages, calls `chatClient.prompt().messages(messages).tools(chatTools).call()`, stores USER + ASSISTANT rows in `chat_history`.
- `ChatTools` uses Spring AI's `@Tool` / `@ToolParam`; tools return an `"Error executing …"` string on failure so the model can recover.
- **Safety by design:** the only trade-related tool is `placeOrder`, which calls `pendingOrderService.stage(...)`. Confirm/cancel exist **only** as authenticated REST endpoints (`PendingOrderController`) that the UI calls on button click. The model physically has no tool to execute money movement.
- `pending_actions` has a **partial unique index** (`WHERE status = 'PENDING'`) → at most one open proposal per user, enforced by the DB (V21).

---

## Module 8 – Research agent (plan → act → observe → validate)

**Files:** `…/service/agent/ResearchAgentOrchestrator.java`, `AgentRunStateMachine.java`, `RetryingToolExecutor.java`, `DefaultRetryClassifier.java`, `config/AgentGuardrailProperties.java`, `AgentToolRegistry.java`, `ResearchAgentTools.java`, `AgentProposalTools.java`, `service/SseTraceService.java`; frontend `components/research/ResearchAgentBody.tsx`.

What the loop really does (read the code, not just the README):

1. `POST /api/v1/agent/research/{symbol}` starts the run on a **virtual thread** and returns `{sessionId}`; the UI opens the SSE trace.
2. One-run-per-user guard (`activeUsers` set).
3. **Planning turn with tools withheld**, then the act/observe loop. Tool calls are executed **manually** via `ToolCallingManager.executeToolCalls` so each step can be persisted (`agent_steps`) and streamed.
4. **Guardrails** (`application.properties`): `max-steps=8`, `tool-timeout-seconds=15`, `tool-max-retries=2`, `run-timeout-seconds=120`, `approval-timeout-seconds=300`.
5. **Failure handling:** the same tool failing twice in a row → `REPLANNING` message telling the model to change approach.
6. **Context compaction:** after `context-summarize-after-steps=5`, older tool round-trips are collapsed into one summary message (assistant tool-call + its tool response removed _together_).
7. **Long-term memory:** summary of the user's last 3 completed runs on that symbol is injected as a system message.
8. **Deterministic validation** (`validateReport`, not an LLM): needs ≥1 successful observation and, for the default goal, ≥4 of 5 report sections.
9. Optional `proposeTrade` → stage → run enters `AWAITING_APPROVAL`, polling every second up to 300 s.
10. If max steps hit: one forced tool-free synthesis call, status `MAX_STEPS_REACHED`. Report saved as a `ResearchNote` (`generated_by = AGENT`).

The README lists 5 phases; the code has more (`VALIDATE`, `AWAITING_APPROVAL`) – README is slightly stale.

**Bug story:** Groq returned a `reasoning_content` field that Spring AI echoed back on replay → HTTP 400. Fix: `ReasoningContentSupport.strip(messages)` before each `chatModel.call` (commit `9436e37`; found only by an end-to-end run because mocked tests didn't exercise it).

---

## Module 9 – RAG knowledge base

**Files:** `…/rag/ingest/*`, `rag/retrieval/*`, `rag/chunking/*`, `rag/eval/*`, `scheduler/NewsSyncScheduler.java`, `resources/rag/*.json`.

- Ingest: static corpus at startup (`KnowledgeBaseStartupIngestor`) + daily Finnhub news at 06:00 (`quantedge.rag.news.sync-cron`), de-duplicated, 90-day retention.
- Chunking strategies: fixed-size, recursive (default, 800 chars / 120 overlap), semantic.
- Retrieval: **dense** (Qdrant cosine on MiniLM embeddings) + **recency boost** (`RecencyRanking`). Production tool uses dense-only; the **eval harness** also tests hybrid (dense + `Bm25Index` fused with **Reciprocal Rank Fusion**, `score = Σ 1/(60+rank)`) and LLM rerank against `gold_set.json` (metrics in `EvalMetrics`).
- Both AI surfaces expose it as a normal tool `queryKnowledgeBase`.

---

## Module 10 – Time Machine, comparison, exports

- `TimeMachineService`: replays all `OrderExecution`s up to a date (`TransactionReplayer`), prices holdings with historical candles, ranks best/worst decisions. Cash = **hard-coded 10,000 start + replayed cash delta** (so wallet top-ups are not reflected – known gap).
- `StockComparisonService`: overlay normalised price series for several symbols.
- `service/export/`: `PortfolioPdfService`, `TaxPnlPdfService` (iText7), `TradeHistoryCsvService` (OpenCSV), `PnlCalculationService`.

---

## Module 11 – Frontend structure

- **Routing:** `src/app/(app)/*` (dashboard, companies, stocks/[symbol], orders, portfolio, watchlist, compare, activity, wallet, research, chat) share `layout.tsx` with `OrderStreamListener`, `AppTopbar`, `MarketStatusBanner`, `ChatWidget`. `(auth)/login|register` and `oauth2/callback` are public.
- **State:** server state = React Query (`Providers`, `staleTime: 60_000`); form state = react-hook-form; no global store (the `stores/` folder only has `.gitkeep`).
- **Hooks:** one hook per feature (`useDashboard`, `usePlaceOrder`, `useOrderStream`…) so components stay presentational.
- **SSE:** `lib/sse/orderStream.ts` builds `EventSource(.../api/orders/stream?token=…)` and listens for `order-fill`.
- **Config:** `lib/config.ts` – `API_BASE_URL` (empty = relative, same-origin) and `DIRECT_BACKEND_URL` for SSE/OAuth.

---

## Core user flows (end to end)

### Flow A – Login

Login form → `POST /api/auth/login` (`AuthController.login`) → `AuthService.login` (rate-limit check → `AuthenticationManager` + BCrypt → `issueTokens`) → `RefreshTokenService.store` (hash) → response body `{accessToken}` + `Set-Cookie refreshToken` → frontend stores access token → redirected to dashboard → dashboard GraphQL query carries `Authorization` header → `JwtAuthFilter` authenticates → `DashboardResolver` → `DashboardService` → Postgres/Redis → JSON.

### Flow B – Market buy

`components/trade/OrderTicket.tsx` → `useTradeOrder` (market; `usePlaceOrder` is the limit/stop variant) → `placeOrder()` in `lib/api/orders.ts` → `POST /api/orders/buy` → `OrderController` → `OrderService.buy` → `QuoteService` (Redis → Finnhub on miss) → `TradeExecutionService.applyFill` (balance check, portfolio average cost recompute) → `Order(FILLED)` + `OrderExecution` saved → `@Auditable` writes audit row → response → React Query invalidates dashboard/portfolio.

### Flow C – Limit order fill

See the sequence diagram in [03-architecture.md](03-architecture.md#3-request-flow--place-a-limit-order-rest--db--kafka--sse).

### Flow D – Ask AI to buy, then accept

See section 5 of [03-architecture.md](03-architecture.md).

---

## Design patterns used

| Pattern                                                  | Where                                                                          |
| -------------------------------------------------------- | ------------------------------------------------------------------------------ |
| Layered architecture (controller → service → repository) | whole backend                                                                  |
| DTO + Mapper                                             | `dto/`, `mapper/` (MapStruct)                                                  |
| Cache-aside                                              | `QuoteService`, `*Cache`                                                       |
| Observer / pub-sub                                       | Kafka topics, `OrderSseRegistry`                                               |
| Strategy                                                 | `ChunkerFactory` → `FixedSizeChunker` / `RecursiveChunker` / `SemanticChunker` |
| State machine                                            | `AgentRunStateMachine` + `AgentRunStatus`                                      |
| Proxy / AOP                                              | `@Auditable`, `@Transactional`                                                 |
| Pure-function domain logic                               | `OrderTriggerEvaluator`                                                        |
| Human-in-the-loop (approval gate)                        | `PendingOrderService`                                                          |
| Retry with classification                                | `RetryingToolExecutor`, `RetryClassifier`                                      |

## Security measures (summary)

BCrypt passwords · two JWT secrets · 15-min access tokens · rotating, hashed, httpOnly refresh tokens with reuse detection · login lockout · OAuth email-verified check + pre-hijack fix · CORS allow-list with credentials · stateless sessions · secrets only via env vars (`.env.example`) · Razorpay HMAC verification · webhook refuses without secret · LLM cannot execute trades · agent has read-only + propose tools only · non-root Docker users · `server_tokens off` in nginx · per-user ownership check on the agent trace stream (`sseTraceService.isOwner`) and on order cancel (`filter(o -> o.getUser().getId().equals(...))`).

---

## Concepts to revise

| Concept                               | One-line definition                                                                           |
| ------------------------------------- | --------------------------------------------------------------------------------------------- |
| REST                                  | Resource-oriented HTTP API; verbs (GET/POST/DELETE) express intent                            |
| GraphQL                               | Single endpoint; client specifies the exact fields it wants                                   |
| SSE                                   | One-way server→browser stream over HTTP (`text/event-stream`)                                 |
| WebSocket                             | Two-way persistent connection (not used here)                                                 |
| JWT                                   | Signed token carrying claims (`sub`, `exp`); server verifies the signature, no session lookup |
| Access vs refresh token               | Short-lived token for API calls vs long-lived token only for getting new access tokens        |
| httpOnly cookie                       | Cookie JS can't read → protects against XSS theft                                             |
| XSS / CSRF                            | Script injection / forged cross-site requests using the browser's cookies                     |
| SameSite                              | Cookie attribute restricting cross-site sending (CSRF defence)                                |
| CORS                                  | Browser rule on cross-origin calls; server whitelists origins                                 |
| BCrypt                                | Slow, salted password hash                                                                    |
| OAuth2                                | Delegated login (Google proves who you are)                                                   |
| ORM / JPA / Hibernate                 | Maps Java objects to DB rows                                                                  |
| N+1 problem                           | One query for a list + N queries for related rows                                             |
| Transaction / ACID                    | All-or-nothing DB work                                                                        |
| Pessimistic lock                      | `SELECT … FOR UPDATE`; other writers wait                                                     |
| Optimistic lock                       | Version column; fail on conflicting update (not used here)                                    |
| Idempotency                           | Doing it twice has the same effect as once                                                    |
| Race condition / lost update          | Two concurrent writers overwrite each other                                                   |
| Flyway migration                      | Versioned SQL scripts applied in order                                                        |
| Partial unique index                  | Uniqueness only for rows matching a condition                                                 |
| Dependency Injection                  | Framework supplies a class's collaborators                                                    |
| AOP                                   | Add behaviour (logging, audit, tx) around methods without editing them                        |
| Spring proxy / self-invocation        | Annotations like `@Transactional` work via proxies; internal `this.call()` bypasses them      |
| Virtual threads                       | Cheap JVM threads (Java 21) for blocking work                                                 |
| Kafka topic / consumer group / offset | Named log / group sharing consumption / position in the log                                   |
| Manual ack                            | Commit offset only after processing succeeds (at-least-once)                                  |
| Cache-aside / TTL                     | Read cache first, load on miss; entries expire                                                |
| Rate limiting                         | Cap requests per time window                                                                  |
| Embedding                             | Vector representing text meaning                                                              |
| Vector DB                             | Stores embeddings; nearest-neighbour search                                                   |
| RAG                                   | Retrieve relevant text, give it to the LLM to ground the answer                               |
| BM25                                  | Keyword relevance scoring                                                                     |
| Reciprocal Rank Fusion                | Merge ranked lists using `1/(k+rank)`                                                         |
| Tool calling                          | LLM returns a structured request to run a function                                            |
| Agent loop                            | Plan → act → observe → repeat with guardrails                                                 |
| Human-in-the-loop                     | A person must approve a risky action                                                          |
| HMAC signature                        | Hash with a secret key proving the message wasn't forged                                      |
| Webhook                               | Server-to-server callback when an event happens                                               |
| Reverse proxy                         | Server (nginx) forwarding requests to internal services                                       |
| Multi-stage Docker build              | Build in a fat image, ship a slim one                                                         |
| React Query                           | Server-state cache + refetch for React                                                        |
| App Router / route groups             | Next.js folder-based routing; `(group)` doesn't appear in the URL                             |
| Conventional Commits                  | `feat(scope): message` format                                                                 |

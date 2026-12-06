# 06 – Interview Question Bank (66 questions)

> Prev: [07-project-pitch.md](07-project-pitch.md) · Next: [08-revision-cheatsheet.md](08-revision-cheatsheet.md) · Practice with [09-mock-interview-prompt.md](09-mock-interview-prompt.md)

**How to use:** answers are first-person and fresher-level. Replace anything marked `TODO: confirm` with your real story. Never claim something you can't explain – the follow-ups will find it.

**Contents**

- [Top 10 most-likely](#top-10-most-likely-questions)
- [A. Project deep-dive / viva](#a-project-deep-dive--viva)
- [B. Tech-stack concepts](#b-tech-stack-concepts)
- [C. System design & scaling](#c-system-design--scaling)
- [D. Code-level questions](#d-code-level-questions)
- [E. Behavioral (STAR)](#e-behavioral-star)
- [F. Multi-agent research and ML (newer features)](#f-multi-agent-research-and-ml-newer-features)

---

## Top 10 most-likely questions

### T1. Tell me about your project.

**Difficulty:** Easy
**Answer:** "QuantEdge is a simulated stock research and trading platform. Users get $10,000 of virtual money, research 20 US stocks, place market, limit and stop orders, use an AI chat assistant and a multi-agent research desk, and see an ML risk forecast for each stock. Frontend is Next.js with TypeScript; backend is Spring Boot 4 on Java 21 with PostgreSQL, Redis, Kafka and Qdrant. I used REST for writes, GraphQL for reads and SSE for push. The parts I'm proudest of are the Kafka-based order matching with safe concurrency, and making the AI only able to _propose_ trades."
**Follow-ups:**

- _Why simulated?_ "So I could focus on engineering problems like concurrency and safety without regulation or real money."
- _How big is it?_ "21 tables, 28 migrations, 34 REST endpoints and 26 GraphQL queries, about 60 backend test files plus Python tests for the ML service."
  **Red flag:** Listing every technology without saying what _you_ did or why.

### T2. Why this project and why this stack?

**Difficulty:** Easy
**Answer:** "I wanted a project beyond CRUD – something with money, timing and failures, because that's where real backend problems show up. I chose Java/Spring Boot because it's the most common enterprise stack and I wanted to learn transactions, security and messaging properly. Next.js because it's the standard React framework with file-based routing." `TODO: confirm your personal reason`
**Follow-ups:**

- _Why not Node?_ "Strong typing, mature transaction support and Spring Security; I wanted to learn that ecosystem."
- _Why Kafka in a small project?_ "Honestly, a simple in-process queue would work at this scale. I chose it to learn event-driven design, manual acknowledgements and at-least-once delivery, and it does decouple price fetching from matching."
  **Red flag:** "Because it's trendy" or "because the tutorial used it".

### T3. What was the hardest bug you faced?

**Difficulty:** Medium
**Answer (STAR):** "**Situation:** After adding the Kafka order matcher, two orders from one user triggered by the same price tick could both fill. **Task:** make fills correct under concurrency. **Action:** I realised my pessimistic lock only protected the _order_ row, but a fill also reads and rewrites the user's balance and portfolio. Two parallel fills could overwrite each other's balance. I grouped open orders by user: different users run in parallel on virtual threads, one user's orders run sequentially. I also made one failing order not skip the rest. **Result:** no lost balance updates; commit `f2235ba`." `TODO: confirm this was your own experience`
**Follow-ups:**

- _Why not lock the user row?_ "Also valid – `SELECT … FOR UPDATE` on the user, or optimistic locking with `@Version`. Grouping was simpler, but it only protects the matcher path, not a concurrent market order from the web. That's a known gap."
- _How did you test it?_ "Unit tests for the trigger logic and an integration test `OrderMatcherIntegrationIT`; I'd add a real concurrent test next."
  **Red flag:** Saying "it's perfect now" – be upfront about the market-order gap.

### T4. How do you stop an order from being filled twice?

**Difficulty:** Medium
**Answer:** "Kafka is at-least-once, so the same price event can arrive twice. In `OrderMatcherService.attemptFill` I load the order with `PESSIMISTIC_WRITE` (`findWithLockById`), then check `status == OPEN`. If it's already `FILLED`, I return immediately. The fill – balance, portfolio, order status and execution row – happens in one transaction, and I ack the Kafka message only after processing."
**Follow-ups:**

- _What if the app crashes after commit but before ack?_ "The message is redelivered; the status check makes it a no-op."
- _Is that idempotency?_ "Yes – processing the same event twice has the same effect as once."
  **Red flag:** Confusing it with "exactly-once Kafka" – I'm not using Kafka transactions.

### T5. Explain your authentication flow.

**Difficulty:** Medium
**Answer:** "Login returns a 15-minute JWT access token in the JSON body and sets a 7-day refresh token as an httpOnly cookie scoped to `/api/auth`. The frontend keeps the access token in localStorage and sends it as a Bearer header. `JwtAuthFilter` verifies it and loads the user. On a 401 the frontend calls `/api/auth/refresh` once; the backend marks the old refresh token as used and issues new ones. If an already-used refresh token appears, I revoke all of that user's tokens, treating it as theft. Only a SHA-256 hash of the refresh token is stored."
**Follow-ups:**

- _Why two secrets?_ "So a refresh token can never validate as an access token."
- _Why is the access token in localStorage?_ "Trade-off: it's exposed to XSS, but it's short-lived and the long-lived token is httpOnly. A safer option is keeping it only in memory."
  **Red flag:** Claiming it's "fully secure". Mention the localStorage trade-off yourself.

### T6. How do you make sure the AI can't place trades on its own?

**Difficulty:** Medium
**Answer:** "By design, not by prompt. The model's only trade tool, `placeOrder`, calls `PendingOrderService.stage()`, which inserts a `pending_actions` row. Confirming is a separate authenticated REST endpoint (`/api/v1/chat/pending-order/confirm`) that the UI calls when the user clicks Accept. The model has no tool for that, so even a prompt-injection can't execute a trade. The DB also has a partial unique index, so a user can have only one pending proposal."
**Follow-ups:**

- _What about the research agent?_ "Same rule: `proposeTrade` stages and the run waits in `AWAITING_APPROVAL` up to 300 s."
- _What if the user clicks Accept twice?_ "`confirm` loads the current `PENDING` row and marks it `CONFIRMED` first, so a second call finds nothing. One gap: it isn't wrapped in a single transaction with the order execution, so a failed buy leaves it marked confirmed." `TODO: verify`
  **Red flag:** "I told the AI in the prompt not to."

### T7. Why REST for writes, GraphQL for reads and SSE for push?

**Difficulty:** Medium
**Answer:** "Reads like the dashboard need many related fields, so GraphQL lets the frontend ask for exactly what it needs in one request. Writes are simple commands, and REST gives clear status codes and easy `@Valid` validation. Fill notifications and the agent trace are one-way server pushes, so SSE is simpler than WebSocket and auto-reconnects. I wrote this as a rule in CLAUDE.md so I stayed consistent."
**Follow-ups:**

- _Downsides of GraphQL?_ "Caching and N+1 problems need care, and it's more setup."
- _Why not WebSocket?_ "I don't need client→server messages over the stream."
  **Red flag:** "GraphQL is better than REST."

### T8. Why Kafka? What does it do in your app?

**Difficulty:** Medium
**Answer:** "Two topics. `stock-prices`: a scheduler publishes a price per symbol; the matcher consumes it to fill crossing limit/stop orders. `executed-trades`: published after commit, consumed to push an SSE event. Manual acks mean I only advance the offset after the DB transaction succeeds. It decouples slow price fetching from matching and lets me replay."
**Follow-ups:**

- _Partitions/consumer group?_ "One consumer group `quantedge-order-matcher`; topics use defaults (1 partition), so matching is sequential per tick. To scale I'd partition by symbol – the message key is already the symbol."
- _What if Kafka is down?_ "Price sync fails to publish; market orders still work because they don't use Kafka." `TODO: verify behaviour`
  **Red flag:** Saying it gives "exactly once".

### T9. How did you use AI tools while building this, and what was your own contribution?

**Difficulty:** Medium (very likely in 2026)
**Answer:** `TODO: confirm` "I used Claude Code as a pair programmer, guided by a CLAUDE.md that I wrote with the architecture rules and git workflow. I decided the architecture, the API split and the safety rules, and I reviewed and ran everything. Real examples where I had to understand and debug: the Groq `reasoning_content` 400 error that only appeared in an end-to-end run, and the Maven dependency clash between two JSON-schema libraries. I can explain any file in the repo."
**Follow-ups:**

- _Could you build it without AI?_ "Slower, but yes for the core; I'd look up library APIs more."
- _Pick a file and explain it line by line._ Pick `OrderMatcherService` and be ready.
  **Red flag:** Hiding it, or saying "AI wrote it". Honesty plus understanding wins.

### T10. What would you improve, and how would it scale?

**Difficulty:** Hard
**Answer:** "Top fixes: (1) protect the balance with optimistic `@Version` or a row lock so market orders and matcher fills can't race; (2) move the login rate limiter and SSE registry out of memory (Redis / pub-sub) so I can run multiple instances; (3) partition Kafka by symbol; (4) re-enable CI and raise JaCoCo from 40% to 80%; (5) store the access token in memory instead of localStorage."
**Follow-ups:**

- _Which first?_ "The balance race (1) – it's about money correctness."
- _What breaks first at 10×?_ "Redis/Finnhub rate limits and the single-instance SSE map."
  **Red flag:** "Nothing, it's finished."

---

## A. Project deep-dive / viva

### Q11. Walk me through what happens when a user buys a stock at market price.

**Difficulty:** Easy
**Answer:** "`OrderTicket` → `useTradeOrder` → `POST /api/orders/buy`. `OrderService.buy` gets the quote via `QuoteService` (Redis first, Finnhub on miss), `TradeExecutionService.applyFill` checks balance, deducts cost and updates the portfolio's average cost, then I save an `Order(FILLED)` and an `OrderExecution`, all in one `@Transactional`. `@Auditable` writes an audit row."
**Follow-ups:** _What if balance is too low?_ "`InsufficientBalanceException` → transaction rolls back → 4xx via `GlobalExceptionHandler`."

### Q12. How is the average cost calculated?

**Difficulty:** Easy
**Answer:** "On a buy: `(oldQty × oldAvg + newQty × price) / (oldQty + newQty)`, rounded to 2 decimals HALF_UP in `TradeExecutionService.applyBuyToPortfolio`. A sell reduces quantity and keeps the average; selling everything deletes the row."
**Follow-ups:** _Why BigDecimal?_ "Floating point can't represent decimals exactly; money needs exact arithmetic."

### Q13. Describe your database design.

**Difficulty:** Medium
**Answer:** "21 tables via Flyway. The core 15: `users`, `companies`, `portfolios` (unique user+company), `orders` + `order_executions`, `watchlists`, `audit_logs`, `chat_history`, `research_notes`, `agent_runs` + `agent_steps`, `pending_actions`, `wallet_transactions`, `refresh_tokens`, `oauth_codes`. Then the add-ons: `alerts` + `notification_outbox` for price alerts, `attachments` + `agent_run_attachments` for the multimodal agents, `risk_forecasts` for the ML model, and `backtest_runs` for the strategy backtester. UUID primary keys, indexes on foreign keys and on audit filters, a unique `idempotency_key` on orders, and a partial unique index on pending actions."
**Follow-ups:** _Why UUIDs?_ "Non-guessable, can be generated without DB round trip. Cost: bigger indexes."

### Q14. Why a modular monolith instead of microservices?

**Difficulty:** Medium
**Answer:** "One developer, one deployment, shared transactions (a fill touches balance, portfolio and order atomically). Microservices would add network failures and distributed transactions with no benefit at this size. Packages are separated so I could split later."

### Q15. How does your caching work, and what are the TTLs?

**Difficulty:** Easy
**Answer:** "Cache-aside through Upstash Redis. Prices 15 min (matches the sync interval), news 1 h, profiles/indicators/fundamentals 24 h. If Redis fails I log and fall back to the API – cache is an optimisation, not a dependency. External API limits (Finnhub 60/min, Alpha Vantage 25/day) are why this matters."
**Follow-ups:** _Stale price risk?_ "Market orders fill at a price up to 15 min old. For a simulator that's acceptable; I'd lower the TTL for a real product."

### Q16. How does the audit log work?

**Difficulty:** Medium
**Answer:** "An `@Auditable` annotation and an AspectJ `@Around` advice. After the method succeeds it evaluates a SpEL expression for the entity id, collects the arguments as JSON, takes the user from the `SecurityContext` and the IP from the request, and saves an `AuditLog`. The wallet service writes its own row because the webhook has no authenticated user."
**Follow-ups:** _Is the audit in the same transaction?_ "The aspect wraps the transactional method from outside, so the audit insert is a separate step; if it fails I log and don't break the trade."

### Q17. How does the wallet top-up stay safe?

**Difficulty:** Medium
**Answer:** "Backend creates the Razorpay order; the browser pays in Checkout.js; the backend verifies the HMAC-SHA256 signature before crediting. A webhook is a backup. Crediting does an atomic `PENDING → COMPLETED` update; if zero rows change, it does nothing, so the two paths can't double-credit. It's Test Mode only."
**Follow-ups:** _Does verify-payment check the order belongs to the caller?_ "The signature proves the payment is real and credits the order's own user; I don't compare it to the logged-in user. A cheap hardening would be adding that check." `TODO: decide`

### Q18. How did you test the project?

**Difficulty:** Medium
**Answer:** "About 60 backend test files with roughly 290 `@Test` methods, plus pytest for the ML service: pure unit tests (`OrderTriggerEvaluatorTest`, `PnlCalculationServiceTest`), Mockito service tests, resolver tests, security tests, and Testcontainers-based integration tests (`AuthSecurityIT`, `OrderMatcherIntegrationIT`, `ResearchAgentOrchestratorIT`). `mvn test` uses an H2 profile for speed. On the ML side, a test changes every future bar and checks no feature changes, so there's no lookahead. Coverage gate is 40% right now; CI workflow exists but is commented out."
**Follow-ups:** _Why only 40%?_ "Context tests couldn't boot at first; I lowered the gate temporarily (comment in `pom.xml`) and plan to raise it."
**Red flag:** Overstating coverage.

### Q19. How did you manage the codebase (git workflow)?

**Difficulty:** Easy
**Answer:** "Branch per feature (`phase-<n>/<name>`), Conventional Commits, merge to main only when green. Lefthook runs formatters and linters pre-commit, commitlint on the message, and tests before push. Spotless and Checkstyle run in `mvn verify`."

### Q20. How does the frontend get its data and show loading/error states?

**Difficulty:** Easy
**Answer:** "Hooks in `src/hooks` wrap React Query around GraphQL/REST helpers. Each feature has a `*States.tsx` component for loading/empty/error. `apiRequest` parses backend error JSON and throws an `ApiError` with the message and status."

---

## B. Tech-stack concepts

### Q21. What is dependency injection and how does Spring do it?

**Difficulty:** Easy
**Answer:** "Instead of a class creating its dependencies, Spring creates beans and passes them in – I use constructor injection with Lombok's `@RequiredArgsConstructor`. It makes classes testable because I can pass mocks."

### Q22. How does `@Transactional` work? Any gotchas?

**Difficulty:** Medium
**Answer:** "Spring wraps the bean in a proxy that begins/commits/rolls back a transaction around the method; runtime exceptions roll back. Gotcha: self-invocation (`this.method()`) bypasses the proxy. I hit this in `OrderMatcherService`, where `attemptFill` is called from `matchSymbol`; I injected the bean's own proxy with `ObjectProvider`."
**Follow-ups:** _Why not `@Lazy`?_ "It caused `BeanCurrentlyInCreationException` at startup."

### Q23. What's the N+1 problem?

**Difficulty:** Medium
**Answer:** "One query to load N parents, then N queries for each lazy child. Fix with `JOIN FETCH`, entity graphs or batch fetching. I'd check my order list: `OrderService.toOrderSummaryResponse` touches `order.getCompany()` per order, so it can cause N+1 – I'd add a fetch join." `TODO: verify with SQL logging`

### Q24. What is JWT? Is it encrypted?

**Difficulty:** Easy
**Answer:** "Header.payload.signature, Base64-encoded and **signed**, not encrypted – anyone can read the payload, nobody can alter it without the secret. So no secrets inside. Mine contains only the subject (email) and expiry."

### Q25. Explain CORS and CSRF. Do you need CSRF protection?

**Difficulty:** Medium
**Answer:** "CORS is the browser blocking cross-origin reads unless the server allows the origin; I allow-list `FRONTEND_URL`. CSRF abuses automatically attached cookies. I disabled CSRF because API calls authenticate with an Authorization header, not a cookie. The only cookie is the refresh token, scoped to `/api/auth` with SameSite=Lax."
**Red flag:** "I disabled it because it was annoying."

### Q26. BCrypt – why not SHA-256 for passwords?

**Difficulty:** Easy
**Answer:** "SHA-256 is fast, so attackers can brute-force billions per second. BCrypt is deliberately slow and salted per password."

### Q27. GraphQL vs REST – when would you choose which?

**Difficulty:** Medium
**Answer:** "GraphQL for read-heavy, nested screens with varied field needs; REST for simple commands, file downloads (PDF/CSV), webhooks and streaming. Mixing them is fine if the rule is clear."

### Q28. SSE vs WebSocket vs polling?

**Difficulty:** Medium
**Answer:** "Polling = repeated requests; SSE = one-way stream over HTTP with automatic reconnect; WebSocket = two-way. I need only server→client. SSE limits: `EventSource` can't send headers (I pass the token as a query parameter on two specific paths), and proxies may buffer (nginx config turns buffering off)."

### Q29. Kafka basics – topic, partition, consumer group, offset.

**Difficulty:** Medium
**Answer:** "A topic is a named log split into partitions. Consumers in a group share partitions; each partition goes to one consumer in the group. The offset is the consumer's position. With `enable-auto-commit=false` and manual ack, I commit the offset only after processing, so a crash causes redelivery (at-least-once)."

### Q30. What is Redis TTL and why use it?

**Difficulty:** Easy
**Answer:** "Time-to-live – the key auto-expires. It bounds staleness and memory. I set it via `SET key value EX seconds` in `RedisCacheClient.set`."

### Q31. Why React Query instead of Redux or useEffect+fetch?

**Difficulty:** Easy
**Answer:** "Most of my state is server state. React Query gives caching, deduplication, background refetch and invalidation (I invalidate `dashboard` and `portfolio` after a trade). I didn't need a global client store."

### Q32. What is the Next.js App Router? What are route groups?

**Difficulty:** Easy
**Answer:** "File-system routing in `src/app`. `(app)` and `(auth)` are route groups – folders in parentheses organise routes and layouts without changing the URL. `(app)/layout.tsx` provides the sidebar, header, chat widget and SSE listener to all logged-in pages."

### Q33. What is AOP?

**Difficulty:** Medium
**Answer:** "Aspect-Oriented Programming – cross-cutting logic (audit, transactions, logging) is written once as advice and applied to annotated methods. Mine: `@Auditable` + `@Around`."

### Q34. Docker multi-stage builds – why?

**Difficulty:** Easy
**Answer:** "Build stage has Maven/JDK; runtime stage has only a JRE and the jar, so the image is smaller and has fewer attack surfaces. I also run as a non-root user."

### Q35. What is RAG and how did you implement it?

**Difficulty:** Medium
**Answer:** "Retrieval-Augmented Generation: fetch relevant text and give it to the LLM so answers are grounded. I embed news and notes locally with all-MiniLM-L6-v2 (384-dim), store chunks in Qdrant, and expose `queryKnowledgeBase` as a tool. I built an eval harness comparing chunking strategies, hybrid search (BM25 + Reciprocal Rank Fusion) and LLM reranking against a gold set; production uses dense search plus a recency boost."
**Follow-ups:** _Why local embeddings?_ "Groq has no embeddings endpoint and local means no rate limits."

---

## C. System design & scaling

### Q36. How would you handle 10× users?

**Difficulty:** Hard
**Answer:** "Run multiple stateless backend instances behind a load balancer. First fix in-memory state: `LoginRateLimiter`, `OrderSseRegistry`, the agent's `activeUsers` set. Move them to Redis (limits, pub/sub). Add DB read replicas and check indexes. Keep the cache-first approach so external API limits aren't hit."

### Q37. And 1000× (millions of users)?

**Difficulty:** Hard
**Answer:** "Split the matching engine into its own service, partition Kafka by symbol with consumers per partition, move SSE to a dedicated gateway using Redis/Kafka fan-out, shard or partition orders by user/time, add a real market-data feed via one shared subscription (not per-user calls), CDN for static assets, autoscaling, and observability (metrics, tracing). Honest note: I haven't built these; this is how I'd approach it."

### Q38. SSE with multiple backend instances – what breaks?

**Difficulty:** Hard
**Answer:** "`OrderSseRegistry` is an in-memory map; the Kafka consumer may run on instance A while the user's stream is on B, so the event is lost. Fix: every instance consumes `executed-trades` with a unique consumer group (broadcast) and sends only to its local emitters, or use Redis pub/sub."

### Q39. How would you scale order matching?

**Difficulty:** Hard
**Answer:** "Today one consumer, one partition. Partition by symbol (key already = symbol), so orders for a symbol are matched in order by one consumer, and symbols spread across consumers. Per-user serialization is still needed for balance updates (lock the user row or use `@Version`)."

### Q40. What database indexes matter here?

**Difficulty:** Medium
**Answer:** "Foreign keys (`orders.user_id`, `portfolios.user_id`), the unique `(user_id, company_id)` constraints, audit-log filters (user, action, entity_type, created_at), `refresh_tokens.token_hash`. The matcher queries `orders` by company and status, so a composite index on `(company_id, status)` would help – I only have an index on `user_id` right now." `TODO: verify`

### Q41. How do you prevent cache stampede / thundering herd?

**Difficulty:** Hard
**Answer:** "The scheduler refreshes prices proactively every 15 min, so keys rarely expire under load. For other keys I'd add request coalescing or a short lock, and TTL jitter. I haven't implemented those."

### Q42. How would you rate-limit the API across instances?

**Difficulty:** Medium
**Answer:** "Token bucket or sliding window counters in Redis keyed by user/IP. My current login limiter is an in-memory map, which is per-instance only – documented in its class comment."

### Q43. What if Finnhub is down or rate-limited?

**Difficulty:** Medium
**Answer:** "`PriceSyncScheduler` catches `ExternalApiException`, logs, and skips that symbol. Reads fall back to cached data until TTL. Agent tools go through `RetryingToolExecutor` with timeout and retries, and failures become observations the model can react to."

### Q44. How would you deploy this to production safely?

**Difficulty:** Medium
**Answer:** "Docker images, env-based secrets (never in git; `sync: false` in `render.yaml`), health checks (`/actuator/health/liveness`), Flyway migrations on startup, HTTPS with Secure cookies, a paid plan because free tiers sleep and break SSE and the Kafka consumer. Add CI/CD, backups for Postgres, and monitoring."

---

## D. Code-level questions

### Q45. Explain `OrderTriggerEvaluator`. (`service/OrderTriggerEvaluator.java`)

**Difficulty:** Medium
**Answer:** "A pure static function returning a `Trigger` (fills / convertsToLimit / fillPrice). Limit buy fills when price ≤ limit at `min(limit, price)`; limit sell when price ≥ limit at `max(limit, price)`. Stop-loss: if price crosses the stop (≤ for sell, ≥ for buy) fill at the current price. Stop-limit: on cross it converts to a LIMIT order and waits for the next tick. Pure functions are easy to unit test – no DB needed."
**Follow-ups:** _Why fill at min/max?_ "Price improvement – a buy limit never pays more than the limit."

### Q46. Walk me through `attemptFill`. (`OrderMatcherService.java`)

**Difficulty:** Hard
**Answer:** "`@Transactional`. Load the order with a write lock; return if missing or not `OPEN`. Evaluate the trigger; if stop-limit triggered, switch the type to LIMIT and return; if no fill return. Otherwise call `fillExistingOrder`, then `publishAfterCommit`. If balance/shares are insufficient, set status `REJECTED`."
**Follow-ups:** _Why `publishAfterCommit`?_ "So I never publish a trade event for a transaction that rolls back."

### Q47. Why `ObjectProvider<OrderMatcherService> self`?

**Difficulty:** Hard
**Answer:** "To call `attemptFill` through the Spring proxy so its `@Transactional` applies. A direct `this.attemptFill()` would run without a transaction. `ObjectProvider` defers lookup until after construction to avoid a circular-dependency error."

### Q48. Show how refresh-token reuse is detected. (`RefreshTokenService.consume`)

**Difficulty:** Medium
**Answer:** "Hash the presented token, find the record. If it's already revoked → someone is replaying an old token → `revokeAllForUser` and throw. If expired → throw. Otherwise mark revoked (single use) and return. `AuthService.refresh` then issues a new pair."
**Red flag:** Forgetting the JWT itself is also verified with the refresh secret first.

### Q49. How does `JwtAuthFilter` deal with SSE?

**Difficulty:** Medium
**Answer:** "`EventSource` can't set headers. The filter accepts `?token=` only for `/api/orders/stream` and `/api/v1/agent/trace/…`. Risk: tokens in URLs can appear in logs – mitigated by 15-minute expiry and limiting it to two paths. A better approach is a short-lived one-time stream ticket."

### Q50. Explain `AuditAspect`.

**Difficulty:** Medium
**Answer:** "`@Around("@annotation(auditable)")`; `joinPoint.proceed()`; build a SpEL context with parameter names and `#result`; evaluate `entityId`; serialise non-User args; save; swallow exceptions from auditing with a warning."

### Q51. What does `WalletService.creditWallet` do for idempotency?

**Difficulty:** Medium
**Answer:** "`markCompletedIfPending` is an update query that only matches `PENDING` rows. It returns the count; 0 means already processed, so I return without crediting. The DB, not Java code, decides the winner when verify-payment and the webhook race."

### Q52. How does the agent keep its context from growing forever? (`compactContext`)

**Difficulty:** Hard
**Answer:** "After 5 steps, it finds assistant-tool-call + tool-response pairs, keeps the last two verbatim, and collapses earlier ones into a single summary message capped by a character budget. It removes pairs together because a dangling tool call reference makes the request invalid."

### Q53. What does `validateReport` check, and why isn't it an LLM?

**Difficulty:** Medium
**Answer:** "Non-empty, at least one successful tool observation, and for the default goal at least 4 of 5 required sections. I wanted a deterministic gate – cheap, repeatable, can't be talked around. If it fails once the model gets one retry."

### Q54. Show how Reciprocal Rank Fusion works. (`ReciprocalRankFusion.java`)

**Difficulty:** Hard
**Answer:** "For each list, a chunk at rank _i_ adds `1/(60 + i + 1)`. Sum across the dense and BM25 lists, sort descending. It works on ranks, so I don't need to normalise cosine and BM25 scores that have different scales."

---

## E. Behavioral (STAR)

> Based on real commits. `TODO: confirm` that these match your memory and tweak the wording.

### Q55. Tell me about a time you debugged a hard problem.

**Difficulty:** Medium
**Answer (STAR):** "**S:** Every chat message returned HTTP 500 while other endpoints worked. **T:** find why. **A:** Logs showed `NoClassDefFoundError` for a JSON-schema class. It only occurred when Spring AI built a tool schema, which is why startup and other endpoints were fine. Maven had picked version 5.0.0 for one victools library while another dependency pulled 4.38.0 of its module. I pinned both to 5.0.0 in `dependencyManagement` and verified with a live login + chat. **R:** chat worked; I documented the reason in a `pom.xml` comment (commit `3d27c16`)."

### Q56. Tell me about a time something passed tests but failed in reality.

**Difficulty:** Medium
**Answer (STAR):** "**S:** My new agent planning turn passed unit tests. **T:** verify with the real model. **A:** Running a real research request against Groq returned a 400. Groq's reasoning model adds `reasoning_content`, Spring AI stores it on the assistant message and echoes it back, and Groq rejects it. Mocks never returned that field. I wrote `ReasoningContentSupport.strip()` shared by the advisor and the orchestrator. **R:** the agent worked; lesson: always run one end-to-end test against the real service (commit `9436e37`)."

### Q57. Tell me about a security issue you found and fixed.

**Difficulty:** Medium
**Answer (STAR):** "**S:** Refresh tokens were stored in localStorage and local sign-up didn't verify email ownership. **T:** reduce account-takeover risk. **A:** Moved the refresh token to an httpOnly cookie scoped to `/api/auth`, added rotation with hashed storage and reuse detection, and fixed a pre-hijack scenario – if a Google login matches an unverified local account, I wipe its password and mark it verified. **R:** an XSS can't steal the long-lived token and an attacker's pre-set password stops working (commits `d829a0c`, `2f29375`)."

### Q58. Tell me about a time you made a mistake or had to change a decision.

**Difficulty:** Easy
**Answer (STAR):** "**S:** I started the wallet with Stripe (the old column was `stripe_session_id`). **T:** make it work for my setup. **A:** Switched to Razorpay Test Mode, renamed the table columns in a new migration (V18, because I never edit applied migrations), and made the webhook secret optional since a secret needs a public HTTPS URL. **R:** top-up works locally; the webhook refuses with 503 rather than skipping verification." `TODO: confirm the reason for switching`

### Bonus Q59. How do you handle disagreement or feedback? _(solo project)_

**Difficulty:** Easy
**Answer:** "On this project my feedback came from code review of my own work, linters, failing tests and – honestly – reviewing AI-generated suggestions critically: I rejected or rewrote some. In a team I'd welcome review and discuss trade-offs using evidence." `TODO: confirm`

### Bonus Q60. Why should we hire you?

**Difficulty:** Easy
**Answer:** "I've shipped a complete system and I think about failure modes – retries, idempotency, security – not just happy paths. I'm honest about gaps, like the balance race, and I know how I'd fix them. I learn fast and document decisions."

---

## F. Multi-agent research and ML (newer features)

### Q61. Why did you turn the research agent into several agents?

**Difficulty:** Medium
**Answer:** "Because the inputs needed different things. A chart screenshot needs a vision model, a voice question needs Whisper, and the planner model reads text only. So a supervisor delegates to specialists: Chart Vision, a Document Analyst for PDFs, a Market Data agent with the data tools, and a Verifier. Separating them also gave me a security boundary and kept a 30-page filing out of the planner's context."
**Follow-ups:** _Isn't that over-engineering?_ "Voice I deliberately kept as an input adapter, not an agent, because it doesn't decide anything. I only split where the model or the permissions really differ."
**Red flag:** Calling it "multi-agent" without being able to say what each agent can and can't do.

### Q62. How do you stop a malicious PDF from making the AI trade?

**Difficulty:** Hard
**Answer:** "The agents that read user files have no tools at all, so even if a PDF says 'buy 1000 TSLA' there's nothing they can call. Only the supervisor has `proposeTrade`, and that only stages a proposal the user must click Accept on. Document text is wrapped in `<untrusted_document>` tags, file types come from magic bytes, images are re-encoded, and a run can only reference the user's own attachment ids."
**Follow-ups:** _Could the supervisor be tricked through a specialist's output?_ "In theory it could be persuaded to propose a trade, but the trade still needs the human click. The boundary is in Java wiring, not the prompt."

### Q63. Vision models misread numbers. How do you deal with that?

**Difficulty:** Medium
**Answer:** "A separate Verifier agent checks each claim, like 'support at $180', against real OHLC data that code fetches: the last 90 daily candles, recent highs and lows, moving averages. Each claim comes back CONFIRMED, CONTRADICTED or UNVERIFIABLE. If something is contradicted, the report has to discuss it or validation fails."

### Q64. What does your ML model predict, and why not just predict the price?

**Difficulty:** Medium
**Answer:** "It predicts each stock's volatility over the next 5 trading days and labels it LOW, NORMAL or HIGH against that stock's own past year. Predicting direction from price history is close to a coin flip, so any accuracy claim would be weak. Volatility clusters, so it's genuinely forecastable, and there are standard baselines like HAR-RV to compare against."
**Follow-ups:** _Which model and why?_ "LightGBM on 15 tabular features. It trains in seconds on CPU, captures interactions a linear model misses, and has exact SHAP explanations built in."

### Q65. How did you evaluate it, and how do you know it isn't leaking the future?

**Difficulty:** Hard
**Answer:** "Walk-forward: for each test year from 2010 to 2026 I trained only on earlier years, with a 5-day embargo, and scored that year. That's about 84,000 out-of-sample predictions. It beats HAR-RV, EWMA and persistence on RMSE and QLIKE, and wins against HAR-RV in 15 of 17 years. For leakage, a unit test changes every bar after day t and checks no feature on day t changes, and retraining on shuffled targets gives a negative R². The 3-class regime call is only modest, macro-F1 about 0.45, and I say that openly."
**Red flag:** Quoting a single accuracy number with no baseline.

### Q66. How does the ML service fit into the architecture?

**Difficulty:** Medium
**Answer:** "It's a small stateless FastAPI service, off by default behind `ML_ENABLED`. It never calls external APIs. After the US close, a Spring job loads price bars cache-first, sends them with a shared-secret header, stores one forecast row per stock per day, and pushes an SSE `risk-alert` to holders when a stock turns high-risk. Reads go through GraphQL like everything else. Training and serving share one feature file, so there's no train/serve skew."
**Follow-ups:** _Why not run the model inside the JVM?_ "The ML tooling is in Python, and keeping it a separate service means the backend works the same with it switched off."

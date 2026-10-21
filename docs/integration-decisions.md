# Integration decisions: n8n price alerts and Neo4j knowledge graph

Decisions made while implementing both integrations, with alternatives considered and why. Both
sit behind feature flags (`N8N_ENABLED`, `NEO4J_ENABLED`), default off, and fail safe per the
Global Rules in the originating task.

## Part B: n8n price alerts

### B1 — Backend alerts

- **Condition types kept to `PRICE_ABOVE`/`PRICE_BELOW` only.** The task asked for "condition type
  and threshold" generically. Percent-change or moving-average-cross conditions would need a
  reference price (open, previous close, or a lookback window) that the current data model doesn't
  carry anywhere the evaluator can cheaply read it. Not enough evidence of a required richer
  condition set, so I kept the enum to the two conditions actually specified by example ("price
  alerts") rather than speculatively adding more.
- **Evaluator hooks into `stock-prices` via a second, independent Kafka consumer group**
  (`AlertEvaluatorConsumer`, `backend/src/main/java/com/quantedge/backend/kafka/consumer/AlertEvaluatorConsumer.java`),
  not inside `OrderMatcherConsumer`/`OrderMatcherService`
  (`backend/src/main/java/com/quantedge/backend/kafka/consumer/OrderMatcherConsumer.java`,
  `backend/src/main/java/com/quantedge/backend/service/OrderMatcherService.java`). Alternative
  considered: evaluate inside `PriceSyncScheduler` right after it writes to `PriceCache`
  (`backend/src/main/java/com/quantedge/backend/scheduler/PriceSyncScheduler.java:57-65`). Rejected
  because the Kafka topic already fans out every synced price exactly once per tick and using a
  distinct `groupId` (`quantedge-alert-evaluator`, see `KafkaConsumerConfig.java` for why the
  container factory is manual-ack) guarantees independent delivery without coupling to or touching
  order-matching code at all — satisfies "Do NOT touch order matching... paths" by construction,
  not just by care.
- **Cooldown/idempotency is enforced by an atomic DB claim, not a cache or in-memory lock.**
  `AlertRepository.claimFire` (`backend/src/main/java/com/quantedge/backend/repository/AlertRepository.java`)
  is a conditional `UPDATE ... WHERE last_fired_at IS NULL OR last_fired_at <= :cutoff` returning
  the affected row count. A cached `ActiveAlertsCache` snapshot's `lastFiredAt` is deliberately
  **not** tracked (the cache record has no `lastFiredAt` field at all) — correctness never depends
  on cache freshness, only on the DB claim; a stale cache just means a few extra cheap claim
  attempts per tick while a price stays past threshold within one cooldown window, never a
  double-fire.
- **SSE push reuses `OrderSseRegistry`, not `SseTraceService`.** The task said "if it fits the
  `SseTraceService` pattern" — it doesn't: `SseTraceService`
  (`backend/src/main/java/com/quantedge/backend/service/SseTraceService.java`) is scoped to one
  agent-run trace session at a time, keyed by session id with explicit ownership checks tied to a
  single research run. `OrderSseRegistry`
  (`backend/src/main/java/com/quantedge/backend/sse/OrderSseRegistry.java`) is the already-generic,
  per-user, multi-emitter push mechanism the frontend already holds open via
  `GET /api/orders/stream` (`OrderStreamController.java`) and that `TradeExecutedConsumer` already
  reuses for a different event type (`order-fill`). `alert-fired` is a second event name on the
  same stream — no new SSE endpoint, no new frontend connection.
- **Per-user alert limit** (`quantedge.alerts.max-per-user`, default 20) is a plain `@Value` on
  `AlertService`, not a new entity/table — there was no existing precedent in this codebase for a
  configurable per-user resource cap worth a dedicated settings table, and 20 is an arbitrary but
  reasonable default; adjust via env/config without a migration.

### B2 — Outbox and webhook

- **Outbox status stays `PENDING` until the first failure**, only moving to `FAILED` after a
  failed attempt (with `nextAttemptAt` set), and to `DEAD` once `n8n.dispatcher.max-attempts` is
  exhausted. `SENT` is terminal-success. This makes the dispatcher's due-row query
  (`findByStatusInAndNextAttemptAtBefore`) meaningful: `PENDING` = never attempted yet, `FAILED` =
  has failed at least once, retry scheduled.
- **Dispatcher is entirely skipped (the `@Scheduled` method returns immediately) when
  `N8N_ENABLED=false` or when the URL/secret aren't configured** — not run-but-no-op per row. This
  is what "never blocks price sync" means in practice: zero extra DB queries, zero HTTP attempts,
  when disabled.
- **Payload carries no PII**: `NotificationPayloadFactory`
  (`backend/src/main/java/com/quantedge/backend/service/NotificationPayloadFactory.java`) emits
  only `alertId`, `symbol`, `conditionType`, `threshold`, `price`, `firedAt` — no `userId`, no
  email. This directly satisfies "Payload has no secrets or sensitive personal data," but it also
  means the n8n workflow has no per-user destination to route to from the payload alone — see the
  next decision.
- **No per-user notification-preference entity was added.** The task's design didn't ask for one,
  and none of the 14-table schema in `CLAUDE.md` names one (`alerts` itself didn't exist before
  this change either). Routing to an actual inbox/chat is therefore a **static, workflow-level**
  config (`ALERT_NOTIFY_CHANNEL` env var read inside `n8n/workflows/price-alert.json`), not a
  per-user dynamic choice. This is a real scope limitation, not an oversight — flagged again in the
  final report's risk list.
- **Outbox dispatch query is paginated** (`PageRequest.of(0, 200)` in `NotificationDispatcher`) so
  an extended n8n outage's backlog can't make one scheduled tick load an unbounded result set; it
  spreads across successive 10-second ticks instead.
- **Signing scheme**: HMAC-SHA256 over `timestamp + "." + body`, header `X-QuantEdge-Signature:
sha256=<hex>` plus `X-QuantEdge-Timestamp`, mirroring the trust model of
  `RazorpayWebhookController` (`backend/src/main/java/com/quantedge/backend/controller/RazorpayWebhookController.java`)
  but for a backend-originated payload rather than a third party's. Verified in n8n: confirmed via
  web search that n8n's Webhook node has **no built-in HMAC verification** — the community-standard
  approach is a Code node recomputing the signature over the raw request body (not the
  re-serialized JSON, which can byte-differ from what was signed). Sources:
  [n8n community feature request for native HMAC verification](https://community.n8n.io/t/feature-proposal-hmac-signature-verification-for-webhook-node/223375)
  (still open as of this writing),
  [n8n community: securing webhooks](https://community.n8n.io/t/verify-a-signed-form-webhook-hmac-sha256-in-n8n-then-route-to-google-sheets-telegram-importable-workflow/318758).

### B3 — n8n service and workflow

- **Self-hosted n8n (Community Edition), not n8n Cloud, for local dev** — confirmed by the user to
  proceed on this basis ("use freetier"). Ships under the
  [Sustainable Use License](https://github.com/n8n-io/n8n/blob/master/LICENSE.md), free for
  internal/non-SaaS use, documented in `docs/n8n-setup.md`.
- **`docker-compose.yml`'s `n8n` service is `local` profile only, published to `127.0.0.1:5678`
  only** (not through nginx, not on `0.0.0.0`) — "minimal exposure" per the task, and it has no
  reason to be reachable from outside the host for local development.
- **Not enough evidence to pin an exact current `n8nio/n8n` image tag.** A web search returned
  conflicting version numbers (`2.32.5` vs `1.107.4` from differently-dated sources) with no
  single authoritative current release confirmed. Used `n8nio/n8n:latest` for local dev and
  documented in `docs/n8n-setup.md` that a production deployment should pin an exact tag from
  Docker Hub at deploy time rather than trust this file's tag indefinitely.
- **`NODE_FUNCTION_ALLOW_BUILTIN=crypto` is required** on the `n8n` service for the workflow's
  Code node to use Node's `crypto` module for HMAC verification — n8n's Code node sandbox blocks
  built-in module access by default. This is a long-standing, well-documented n8n behavior; set in
  `docker-compose.yml` and called out in `docs/n8n-setup.md` so it isn't silently forgotten.
- **No `render.yaml` service for n8n.** Render's web services use ephemeral disks, which doesn't
  suit n8n's default SQLite-backed persistence — credentials/workflow state would be lost on every
  deploy. Documented two alternatives (n8n Cloud, or self-hosted with a persistent disk + external
  Postgres) in `docs/n8n-setup.md` instead of guessing at a workable Render Blueprint shape for it.
- **Workflow's exact Code-node accessor names (`$input.first().json.headers`, `.binary.data`) are
  based on n8n's long-standing Webhook/Code node conventions, not confirmed against the specific
  version that will end up installed** — flagged both in the workflow JSON's node notes and in
  `docs/n8n-setup.md`, with an explicit instruction to re-check after any n8n upgrade if
  verification starts failing.

## Part A: Neo4j knowledge graph

_(to be filled in during Part A implementation)_

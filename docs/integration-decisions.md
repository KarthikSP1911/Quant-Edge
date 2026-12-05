# Integration decisions: n8n price alerts, Neo4j knowledge graph, multimodal agents

Decisions made while implementing these three add-ons, with alternatives considered and why.
Parts A and B (Neo4j and n8n) sit behind feature flags (`N8N_ENABLED`, `NEO4J_ENABLED`), default
off, and fail safe: nothing existing depends on either being up. Part C (the multimodal research
desk) is on by default (`MULTIMODAL_ENABLED`) and degrades to text-only research when switched off.

The ML risk forecaster's decisions (why volatility rather than price direction, the model choice,
the walk-forward evaluation, SSE-only risk alerts) are in
[ml-risk-forecaster.md](ml-risk-forecaster.md).

## Part B: n8n price alerts

### B1 — Backend alerts

- **Condition types kept to `PRICE_ABOVE`/`PRICE_BELOW` only.** The task asked for "condition type
  and threshold" generically. Percent-change or moving-average-cross conditions would need a
  reference price (open, previous close, or a lookback window) that the current data model doesn't
  carry anywhere the evaluator can cheaply read it. Not enough evidence of a required richer
  condition set, so I kept the enum to the two conditions actually specified by example ("price
  alerts") rather than speculatively adding more.
  - _Later (`feature/alerts-ui-and-signals`):_ `PCT_CHANGE_UP/DOWN` and `RSI_CROSS_ABOVE/BELOW`
    were added once a cheap reference was available. The previous close comes from the quote the
    price sync already caches, and RSI from cached daily bars (`DailyBarsService`), with the last
    RSI per symbol in Redis so only a real cross fires. No migration was needed: `threshold`
    holds the percent or the level.
- **Evaluator hooks into `stock-prices` via a second, independent Kafka consumer group**
  (`AlertEvaluatorConsumer`), not inside `OrderMatcherConsumer`/`OrderMatcherService`. Using a
  distinct `groupId` (`quantedge-alert-evaluator`) guarantees independent delivery without coupling
  to or touching order-matching code at all — satisfies "Do NOT touch order matching... paths" by
  construction, not just by care.
- **Cooldown/idempotency is enforced by an atomic DB claim, not a cache or in-memory lock.**
  `AlertRepository.claimFire` is a conditional `UPDATE ... WHERE last_fired_at IS NULL OR
last_fired_at <= :cutoff` returning the affected row count. Correctness never depends on cache
  freshness, only on the DB claim.
- **SSE push reuses `OrderSseRegistry`, not `SseTraceService`.** `SseTraceService` is scoped to one
  agent-run trace session at a time; `OrderSseRegistry` is the already-generic, per-user,
  multi-emitter push mechanism the frontend already holds open. `alert-fired` is a second event
  name on the same stream.
- **Per-user alert limit** (`quantedge.alerts.max-per-user`, default 20) is a plain `@Value` on
  `AlertService`, not a new entity/table.

### B2 — Outbox and webhook

- **Outbox status stays `PENDING` until the first failure**, only moving to `FAILED` (retry
  scheduled) or `DEAD` (max attempts exhausted). `SENT` is terminal-success.
- **Dispatcher is entirely skipped when `N8N_ENABLED=false` or misconfigured** — zero extra DB
  queries, zero HTTP attempts, when disabled.
- **Payload carries no PII**: only `alertId`, `symbol`, `conditionType`, `threshold`, `price`,
  `observedValue` (the price, % move or RSI that met the condition), `firedAt` — no `userId`, no email. This means n8n has no per-user destination to route to from
  the payload alone — routing is a static workflow-level config instead (see B3).
- **No per-user notification-preference entity was added** — not asked for, and none of the
  existing schema named one. Flagged as a real scope limitation in the final report.
- **Outbox dispatch query is paginated** (`PageRequest.of(0, 200)`) so an extended outage's backlog
  can't load unbounded in one tick.
- **Signing scheme**: HMAC-SHA256 over `timestamp + "." + body`, mirroring
  `RazorpayWebhookController`'s trust model. Confirmed via web search that n8n's Webhook node has
  **no built-in HMAC verification** — the community-standard approach is a Code node recomputing
  the signature over the raw request body.

### B3 — n8n service and workflow

- **Self-hosted n8n (Community Edition), not n8n Cloud** — confirmed by the user ("use freetier").
  Ships under the Sustainable Use License, free for internal/non-SaaS use.
- **`n8n` service is `local` profile only, published to `127.0.0.1:5678` only** — minimal exposure.
- **Not enough evidence to pin an exact current `n8nio/n8n` image tag** — conflicting version
  numbers from search. Used `:latest` for local dev; documented to pin an exact tag in production.
- **`NODE_FUNCTION_ALLOW_BUILTIN=crypto` is required** on the `n8n` service for the workflow's
  Code node to use Node's `crypto` module — n8n's sandbox blocks built-in modules by default.
- **No `render.yaml` service for n8n** — Render's ephemeral disks don't suit n8n's default
  persistence. Documented n8n Cloud / externally-hosted alternatives in `docs/n8n-setup.md`.
- **Workflow's Code-node accessor names are based on long-standing n8n conventions, not confirmed
  against a specific installed version** — flagged for re-check after any n8n upgrade.

## Part A: Neo4j knowledge graph

### A1 — Model and infrastructure

- **Plain Neo4j Java driver (`org.neo4j.driver:neo4j-java-driver`), not Spring Data Neo4j.** A web
  search found no confirmation of Spring Data Neo4j's Spring Boot 4 compatibility. `GraphQueryService`'s
  design (parameterized Cypher only) doesn't need an OGM anyway. Pinned to `5.28.4` (the 5.x line,
  matching the server image below) rather than an unconfirmed newer 6.x line.
- **Neo4j server image: `neo4j:5.26-community`, not a `2026.x` calendar-versioned tag** — the newer
  line has at least one documented breaking change; the well-established 5.x Community line is the
  safer pin for an environment with no live credentials to validate against.
- **Every bean in `GraphConfig` is individually `@ConditionalOnProperty("neo4j.enabled")`**, not
  just the configuration class — this is what makes `Optional<GraphSyncService>`/
  `Optional<GraphQueryService>` resolve to empty when disabled, so no Bolt connection is ever
  attempted. `GraphSchemaInitializer` applies idempotent constraints/indexes once via
  `@PostConstruct`, matching "a derived projection that can be dropped and rebuilt."
- **Render Blueprint defines no Neo4j service** — same reasoning as n8n; points `NEO4J_URI` at an
  external instance (Neo4j AuraDB Free) instead.

### A2 — Sync (write side)

- **`GraphSyncService` methods never throw** — each wraps its own `MERGE`-only Cypher in a
  try/catch that logs and returns, so a graph failure can never fail the Postgres/Qdrant write it's
  piggybacking on.
- **`Company`/`Sector` nodes are synced from two places**: inside `NewsIngestionService.syncAll()`
  (before that company's news) and again at research-note-save time in
  `ResearchAgentOrchestrator` (closes a bootstrapping gap before the first news sync of the day).
- **Relationship names taken directly from the task's own example**: `IN_SECTOR`, `MENTIONS`,
  `ABOUT`. No NLP/entity-extraction was added to find additional relationships — out of scope.
- **Backfill only rebuilds `Company`/`Sector`/`ResearchNote`** — `NewsArticle` has no permanent
  Postgres table to rebuild from (news lives in Qdrant).
- **Admin gate reuses the existing `AccessDeniedException` pattern** already in
  `ResearchAgentController`, rather than introducing new method-security infrastructure.

### A3 — Read side

- **The variable-length path's depth bound is a validated, clamped `int` interpolated via
  `String.format`, not a bind parameter** — Neo4j's Cypher grammar doesn't accept a query parameter
  for a variable-length relationship range. `depth` is clamped to `[1, maxDepth]` before formatting,
  so this is never a string built from caller input.
- **`RelatedCompany`/`NewsGraphEntry` are flat, self-contained GraphQL types** — no extra Postgres
  round-trip per result.
- **`GraphResolver` is always registered** (unconditional), unlike `GraphQueryService` itself —
  takes `Optional<GraphQueryService>` and returns `[]` when absent, keeping the GraphQL schema
  resolvable regardless of the flag.
- **Graph expansion in `KnowledgeBaseService` is wired into `ResearchAgentTools.queryKnowledgeBase`
  only, not `ChatTools`** — the research agent has a per-run symbol scope (threaded via Spring AI's
  `ToolContext`); the chat agent has no equivalent scope, so forcing a `symbol` parameter onto its
  tool contract would be a larger, unrelated change.
- **`denseSearchWithGraphExpansion` re-uses the existing overfetched candidate pool** rather than
  issuing new graph-targeted Qdrant queries, capped at 3 additional chunks.
- **Could not run `rag/eval/EvalRunner` with and without graph expansion** — no live
  `QDRANT_URL`/`QDRANT_API_KEY`/`GROQ_API_KEY`/`NEO4J_*` credentials in this environment.
  `EvalRunner.java` was deliberately left untouched. The flag defaults off and stays off until
  someone with live credentials confirms a measurable improvement — not assumed or fabricated.

### A4 — Tests

- **`GraphSyncAndQueryIT` instantiates the graph classes directly against a Testcontainers
  `Neo4jContainer`, with no Spring context** — they're plain classes over a `Driver`.
- **Could not execute `GraphSyncAndQueryIT` in this environment — no Docker daemon available.** It
  compiles and follows this repo's existing Testcontainers conventions but is unexecuted, the same
  constraint the project's existing Postgres/Kafka `*IT.java` tests are under in any Docker-less
  environment.
- **`GraphBackfillServiceTest` and the app's full context-load test both passed** with
  `NEO4J_ENABLED` unset, confirming the app starts with every `GraphConfig` bean conditional.

## Part C: Multimodal multi-agent research desk

### C0 — Verified before building (2026-12-05)

Every claim below was checked against the live Groq API with this project's key, not taken from
third-party docs (several of which still list retired models).

- **Live model list (`GET /openai/v1/models`)** returned `openai/gpt-oss-120b`, `openai/gpt-oss-20b`,
  `qwen/qwen3.8-27b`, `whisper-large-v3-turbo`, `whisper-large-v3`, `allam-2-7b`, two
  `llama-prompt-guard-2` models, `openai/gpt-oss-safeguard-20b` and two `orpheus` TTS models.
  **No Llama 4 / Llama 3.2-vision model is served any more**, so the vision default is
  `qwen/qwen3.8-27b`. It stays an env var (`GROQ_VISION_MODEL`) because Groq rotates preview
  models.
- **Vision works over the OpenAI-compatible chat endpoint.** A 200x100 PNG sent as a base64
  `image_url` content part to `qwen/qwen3.8-27b` was described correctly (a red line rising
  left to right). That image cost ~790 prompt tokens in total, which is why images are
  downscaled before sending and why each run has an LLM call budget.
- **Speech-to-text works.** `POST /openai/v1/audio/transcriptions` with
  `model=whisper-large-v3-turbo` returned HTTP 200 with JSON `{"text": ...}` for a 1-second WAV.
- **Spring AI 2.0 ships `OpenAiAudioTranscriptionModel`** (built on the `openai-java` client
  already on the classpath), so voice needs no new dependency.
- **Not verified:** Groq's exact base64 image size limit for `qwen/qwen3.8-27b`. The docs say
  base64 input has a lower limit than URL input; images are re-encoded to a 1568 px long edge,
  which stays well under any limit we found documented.

### C1 — Agent design decisions

- **Agents as tools, not a new framework.** The supervisor is the existing plan/act/observe loop
  in `ResearchAgentOrchestrator`; its tools became handoffs (`SupervisorDelegationTools`, tool
  category `DELEGATE`). That kept persistence, replanning, guardrails, approval and SSE unchanged,
  and needed no new dependency.
- **Spring AI 2.0 has no `internalToolExecutionEnabled` option**, and `ChatModel#call` does not run
  tools by itself, so the manual tool loop already in the orchestrator was correct as it stood
  (plan step 1 turned out unnecessary). `ToolCallingChatOptions#getToolCallbacks()` returns `null`,
  not an empty list, when no tools are set; tests assert "null or empty".
- **Verifier ground truth is computed in code.** `VerifierAgent` fetches 90 daily candles and
  derives the last price, 30-session and full-window low/high and SMA 20/50 itself. The model only
  matches claims to those figures (within 2% = CONFIRMED). A model asked to look numbers up with
  tools could skip the lookup; this way the evidence is always real data.
- **Perception specialists get no tools.** Chart Vision, Document Analyst and Portfolio Extractor
  see untrusted content (images, PDF text wrapped in `<untrusted_document>`), so even a successful
  prompt injection has nothing to call. `ResearchAgentOrchestratorIT` covers a PDF that tells the
  model to call `proposeTrade`: no pending action is created.
- **Voice is an input adapter, not an agent.** Speech-to-text has no decisions to make, so calling
  it an agent would overstate the design. The transcript goes into the input box for the user to
  check, and audio is never stored.
- **One LLM-call budget per run (default 14).** A single research run now fans out into several
  agents, and Groq allows 30 requests/min. Specialists leave one call in reserve so the supervisor
  can always write the final report.
- **Screenshot import checks rows in code, not with the Verifier LLM.** Ticker existence (the
  `companies` table) and "average cost inside the 52-week range" are exact checks. Using a model
  for them would cost a call and add another chance to misread. At most 15 rows are checked per
  screenshot, to bound price-history lookups against the Twelve Data quota.
- **Same bytes, different kind.** `attachments` is unique on `(user_id, sha256)`. Re-uploading a
  file under another kind reuses the row with the new kind instead of failing the constraint.

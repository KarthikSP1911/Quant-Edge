# 08 – Revision Cheat-Sheet (skim in 10 minutes)

> Full detail: [04](04-technical-explanation.md) · [06](06-interview-question-bank.md) · [07](07-project-pitch.md)

## Project in 3 lines

1. **QuantEdge** = simulated stock research + trading app (virtual $10,000, 20 US stocks, no real money).
2. Market/limit/stop orders, **Kafka-backed matching engine**, live SSE fill alerts, portfolio/dashboard, wallet top-up (Razorpay **test mode**).
3. **AI**: chat assistant + multi-agent research desk (supervisor + Chart Vision / Document Analyst / Market Data / Verifier; Spring AI + Groq + Qdrant RAG) that can only _propose_ trades – the user's click executes. **ML**: optional LightGBM 5-day volatility/risk forecaster in a Python FastAPI service.
4. **Optional add-ons** (feature flags, off by default): n8n price-alert webhooks, Neo4j knowledge graph, ML risk forecaster and strategy backtester.

## Tech stack in one line

Next.js 16 / React 19 / TypeScript / Tailwind / React Query → Spring Boot 4 (Java 21) / Spring Security + JWT / JPA + Flyway / GraphQL + REST + SSE → PostgreSQL, Redis (Upstash), Kafka, Qdrant → Groq (text, vision, Whisper), Finnhub, Razorpay → Docker, nginx, Render. Optional: Python 3.11 + FastAPI + LightGBM, Neo4j, n8n.

## Key numbers

| Thing                                               | Number                                                                                                         |
| --------------------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| DB tables / migrations                              | 21 / 28 (V1–V28)                                                                                               |
| REST endpoints / GraphQL queries / REST controllers | 34 (incl. 2 SSE) / 26 / 17                                                                                     |
| Seeded companies; starting balance                  | 20; $10,000                                                                                                    |
| Tests                                               | 59 backend test files, ~288 `@Test` + 18 pytest; JaCoCo gate 40% (target 80%)                                  |
| Commits; dates                                      | 347; 2026-08-07 → 2026-12-06                                                                                   |
| Access / refresh token life                         | 15 min / 7 days                                                                                                |
| Login lockout                                       | 5 failures → 15 min (in-memory)                                                                                |
| Cache TTLs                                          | price 15 min · news 1 h · profile/indicators/fundamentals 24 h                                                 |
| Price sync                                          | every 15 min, 1.1 s between symbols (Finnhub 60/min)                                                           |
| Agent guardrails                                    | 8 steps · 15 s/tool · 2 retries · 120 s run · 300 s approval wait                                              |
| Multi-agent budget; uploads                         | 14 LLM calls per run (all agents) · ≤5 attachments · PDF ≤10 MB/30 pages · bytes purged after 7 days           |
| ML model                                            | LightGBM, 15 features, 5-day horizon; walk-forward 17 years; RMSE 0.490 vs HAR-RV 0.514; regime macro-F1 0.447 |
| ML schedule; portfolio VaR                          | 22:30 UTC Mon–Fri; 1-day 95% VaR = 1.645·σ$/√252                                                               |
| Backtester                                          | 4 strategies · ≤10-year window · next-open fills · 5 bps default slippage · newest 50 runs kept                |
| RAG                                                 | MiniLM 384-dim; chunk 800 / overlap 120; news sync 06:00 daily; 90-day retention                               |
| Wallet rate                                         | $1 = 10 credits                                                                                                |
| Performance numbers                                 | **none measured** – don't invent any (`TODO: measure`)                                                         |
| Users                                               | none known – it's not live (`TODO: confirm`)                                                                   |

## Architecture in 5 bullets

- **Modular monolith** (one Spring Boot app) + Next.js front; nginx gives a single origin.
- **REST writes / GraphQL reads / SSE push**; Kafka is internal only.
- **Cache-first**: Redis → Postgres; external APIs only on a miss.
- **Order engine**: scheduler → Kafka `stock-prices` → matcher (row lock + `OPEN` re-check, per-user sequential) → after-commit `executed-trades` → SSE.
- **AI safety**: LLM stages `pending_actions`; only an authenticated confirm endpoint executes. File-reading agents have no tools; a Verifier checks vision output against real OHLC.
- **Optional add-ons** are flag-gated beans: n8n (transactional outbox + HMAC webhook), Neo4j (rebuildable projection), ML service (stateless, shared secret, nightly job).

```mermaid
flowchart LR
  B[Browser] -->|REST/GraphQL/SSE| S[Spring Boot]
  S --> P[(Postgres)]
  S --> R[(Redis)]
  S <--> K[(Kafka)]
  S --> Q[(Qdrant)]
  S --> L[Groq]
  S -.-> M[ML service]
```

## Top 10 questions – 1–2 line answers

1. **Project?** Simulated trading + AI research app; Kafka order engine; AI can only propose trades.
2. **Why this stack?** Wanted real backend problems (money, concurrency, security); Spring Boot is enterprise standard. `TODO: personal reason`
3. **Hardest bug?** Two fills for one user overwrote the balance → group by user, sequential per user (`f2235ba`).
4. **No double fill?** `PESSIMISTIC_WRITE` lock + `status == OPEN` re-check + manual Kafka ack.
5. **Auth?** 15-min JWT + rotating hashed httpOnly refresh cookie; reuse → revoke all.
6. **AI can't trade?** `placeOrder` tool only stages; confirm endpoint needs the user's click; DB allows one pending per user.
7. **REST+GraphQL+SSE?** Commands / flexible reads / one-way push.
8. **Why Kafka?** Decouple price fetch from matching, replay, at-least-once; honest: simpler options exist.
9. **AI tools use?** Claude Code as pair-programmer; I own design, reviewed, debugged real issues. `TODO: confirm`
10. **Improve/scale?** `@Version`/user lock, Redis for rate limit + SSE fan-out, partition Kafka by symbol, CI + coverage.
11. **Why several agents?** Different inputs need different models; a separate Verifier grades the vision model; tool-less file readers block prompt injection; digests keep the planner's context small.
12. **ML – why volatility, how evaluated?** Volatility clusters (direction ≈ coin flip); walk-forward with embargo vs HAR-RV/EWMA/persistence; leak test + shuffled-target check.

## Core concepts (one line each)

JWT (signed, not encrypted) · refresh-token rotation · httpOnly cookie · CORS/CSRF/SameSite · BCrypt · idempotency · pessimistic vs optimistic lock · `@Transactional` proxy & self-invocation · N+1 · Flyway · partial unique index · AOP · virtual threads · Kafka topic/partition/group/offset · manual ack · cache-aside/TTL · SSE vs WebSocket · GraphQL vs REST · React Query · embeddings/RAG/BM25/RRF · tool calling · agent loop · supervisor/specialist agents · prompt injection · human-in-the-loop · transactional outbox · walk-forward validation · volatility/VaR · SHAP · HMAC/webhook · reverse proxy · multi-stage Docker.

## My 3 challenges (STAR one-liners)

- **Concurrency:** same-tick fills lost a balance update → per-user sequential groups on virtual threads → no lost updates.
- **Auth hardening:** refresh token in localStorage + unverified local sign-up → httpOnly cookie, rotation/reuse detection, pre-hijack fix.
- **LLM integration:** Groq 400 from echoed `reasoning_content` + Maven jsonschema clash → strip helper + pinned versions; learned to test end-to-end with the real service.

## Weak spots + how to defend them

| Weak spot                                          | Defence                                                                        |
| -------------------------------------------------- | ------------------------------------------------------------------------------ |
| Market orders vs matcher can race on balance       | "Known gap; fix is `@Version` or `SELECT … FOR UPDATE` on user."               |
| In-memory rate limiter / SSE registry / agent lock | "Single instance by design; documented; move to Redis to scale."               |
| Access token in localStorage; token in SSE URL     | "Short-lived; refresh is httpOnly; next step in-memory token + stream ticket." |
| 40% coverage, CI disabled                          | "Gate lowered temporarily; plan to raise; tests cover core money logic."       |
| Prices only every 15 min                           | "Free API limits; simulator; would use a streaming feed in production."        |
| Heavy AI-assisted development                      | "I can explain every module; here are bugs I debugged myself."                 |
| Not deployed                                       | "Deploy-ready (Docker, nginx, Render blueprint); `TODO: deploy`."              |
| Regime classifier only modest (macro-F1 0.447)     | "I report it honestly; the volatility forecast itself beats strong baselines." |

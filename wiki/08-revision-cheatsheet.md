# 08 – Revision Cheat-Sheet (skim in 10 minutes)

> Full detail: [04](04-technical-explanation.md) · [06](06-interview-question-bank.md) · [07](07-project-pitch.md)

## Project in 3 lines

1. **QuantEdge** = simulated stock research + trading app (virtual $10,000, 20 US stocks, no real money).
2. Market/limit/stop orders, **Kafka-backed matching engine**, live SSE fill alerts, portfolio/dashboard, wallet top-up (Razorpay **test mode**).
3. **AI**: chat assistant + research agent (Spring AI + Groq + Qdrant RAG) that can only _propose_ trades – the user's click executes.

## Tech stack in one line

Next.js 16 / React 19 / TypeScript / Tailwind / React Query → Spring Boot 4 (Java 21) / Spring Security + JWT / JPA + Flyway / GraphQL + REST + SSE → PostgreSQL, Redis (Upstash), Kafka, Qdrant → Groq, Finnhub, Razorpay → Docker, nginx, Render.

## Key numbers

| Thing                                               | Number                                                                           |
| --------------------------------------------------- | -------------------------------------------------------------------------------- |
| DB tables / migrations                              | 15 / 21 (V1–V21)                                                                 |
| REST endpoints / GraphQL queries / REST controllers | ~25 / 16 / 10                                                                    |
| Seeded companies; starting balance                  | 20; $10,000                                                                      |
| Tests                                               | 35 test files, ~148 `@Test`; JaCoCo gate 40% (target 80%)                        |
| Commits; dates                                      | 254; 2026-08-07 → 2026-10-04                                                     |
| Access / refresh token life                         | 15 min / 7 days                                                                  |
| Login lockout                                       | 5 failures → 15 min (in-memory)                                                  |
| Cache TTLs                                          | price 15 min · news 1 h · profile/indicators/fundamentals 24 h                   |
| Price sync                                          | every 15 min, 1.1 s between symbols (Finnhub 60/min)                             |
| Agent guardrails                                    | 8 steps · 15 s/tool · 2 retries · 120 s run · 300 s approval wait                |
| RAG                                                 | MiniLM 384-dim; chunk 800 / overlap 120; news sync 06:00 daily; 90-day retention |
| Wallet rate                                         | $1 = 10 credits                                                                  |
| Performance numbers                                 | **none measured** – don't invent any (`TODO: measure`)                           |
| Users                                               | none known – it's not live (`TODO: confirm`)                                     |

## Architecture in 5 bullets

- **Modular monolith** (one Spring Boot app) + Next.js front; nginx gives a single origin.
- **REST writes / GraphQL reads / SSE push**; Kafka is internal only.
- **Cache-first**: Redis → Postgres; external APIs only on a miss.
- **Order engine**: scheduler → Kafka `stock-prices` → matcher (row lock + `OPEN` re-check, per-user sequential) → after-commit `executed-trades` → SSE.
- **AI safety**: LLM stages `pending_actions`; only an authenticated confirm endpoint executes.

```mermaid
flowchart LR
  B[Browser] -->|REST/GraphQL/SSE| S[Spring Boot]
  S --> P[(Postgres)]
  S --> R[(Redis)]
  S <--> K[(Kafka)]
  S --> Q[(Qdrant)]
  S --> L[Groq]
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

## Core concepts (one line each)

JWT (signed, not encrypted) · refresh-token rotation · httpOnly cookie · CORS/CSRF/SameSite · BCrypt · idempotency · pessimistic vs optimistic lock · `@Transactional` proxy & self-invocation · N+1 · Flyway · partial unique index · AOP · virtual threads · Kafka topic/partition/group/offset · manual ack · cache-aside/TTL · SSE vs WebSocket · GraphQL vs REST · React Query · embeddings/RAG/BM25/RRF · tool calling · agent loop · human-in-the-loop · HMAC/webhook · reverse proxy · multi-stage Docker.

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

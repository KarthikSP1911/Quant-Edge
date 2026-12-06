# 01 – Project Overview

> Part of the interview-prep wiki. Next: [02-technology-stack.md](02-technology-stack.md) · Index: [README.md](README.md)

> **Assumptions used while writing this wiki** (you did not answer my questions, so I assumed – fix anything wrong):
>
> - **Solo project**, built by you (all git commits are by "Karthik" / "Karthik S Poojary" / "Neo"). `TODO: confirm`
> - You used **Claude Code as an AI pair-programmer** (commit trailers `Co-Authored-By: Claude`, a `CLAUDE.md`, a `.claude/skills` folder). The wiki treats this honestly – see the red flags in [06](06-interview-question-bank.md). `TODO: confirm how much you wrote vs. reviewed`
> - **Not live-deployed yet**; it is deployment-ready (Docker Compose + Render Blueprint). `TODO: confirm live link`
> - Target role: **fresher Java / full-stack developer**.

---

## 1. What is QuantEdge?

**QuantEdge** = "AI-powered stock research, quantified" (tagline from [CLAUDE.md](../CLAUDE.md)).
It is a **simulated** stock research and trading platform. Users get **virtual money** ($10,000 default balance – see `backend/src/main/resources/db/migration/V1__init_users_table.sql`), look up 20 seeded US stocks, place simulated trades, ask an AI assistant / multi-agent research desk for help, see an ML risk forecast for each stock, and backtest simple trading rules against SPY. **No real money is ever traded or charged.**

## 2. Problem it solves

- Beginners want to **practise investing without risking real money**.
- Research is scattered: prices, charts, news, indicators and fundamentals live on different sites.
- Plain chatbots hallucinate numbers and can't safely act on your account.

## 3. Solution (in one paragraph)

One app where you can **research a stock** (live quote, candlestick chart, indicators, fundamentals), **trade it** (market, limit, stop-loss, stop-limit orders filled by a Kafka-backed matching engine), **track your portfolio**, and **ask an AI** that can read your data and _propose_ (never execute) trades. A **research agent** (a supervisor over specialist agents) plans its own steps, reads chart screenshots and filing PDFs, checks what it read against real price data, and writes a Markdown report. An optional **ML model** forecasts each stock's volatility for the next week and flags stocks turning high-risk, and the same Python service runs a **strategy backtester** (test a rule on up to 10 years of prices before trading it).

## 4. Target users

| User                                   | Why they'd use it                                         |
| -------------------------------------- | --------------------------------------------------------- |
| Students / beginners                   | Learn how orders, portfolios and P&L work with fake money |
| Hobby investors                        | Quick AI-assisted research on a symbol                    |
| Recruiters / interviewers (indirectly) | A realistic showcase of backend engineering               |

## 5. Key features (all verified in code)

| #   | Feature                                                                                                                                                                                   | Where to look                                                                                     |
| --- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| 1   | Email/password + Google OAuth2 login, JWT access + rotating refresh token                                                                                                                 | `backend/.../security/`, `service/AuthService.java`                                               |
| 2   | Company list/detail, quotes, candles, indicators, fundamentals                                                                                                                            | `resolver/CompanyResolver.java`, `service/StockDetailService.java`                                |
| 3   | Market orders (instant fill at cached quote)                                                                                                                                              | `service/OrderService.java`                                                                       |
| 4   | Limit / stop-loss / stop-limit orders (async matching via Kafka)                                                                                                                          | `service/OrderMatcherService.java`, `OrderTriggerEvaluator.java`                                  |
| 5   | Live fill notifications over SSE                                                                                                                                                          | `sse/OrderSseRegistry.java`, `kafka/consumer/TradeExecutedConsumer.java`                          |
| 6   | Portfolio, dashboard, watchlist                                                                                                                                                           | `service/DashboardService.java`, `WatchlistService.java`                                          |
| 7   | Audit log via AOP (`@Auditable`) + activity timeline                                                                                                                                      | `aop/AuditAspect.java`                                                                            |
| 8   | Stock comparison + "Time Machine" (replay portfolio at a past date)                                                                                                                       | `StockComparisonService.java`, `TimeMachineService.java`                                          |
| 9   | PDF / CSV exports (portfolio, tax P&L, trade history)                                                                                                                                     | `service/export/`                                                                                 |
| 10  | AI chat assistant with tools (Spring AI + Groq)                                                                                                                                           | `service/ChatService.java`, `config/ChatTools.java`                                               |
| 11  | Human-in-the-loop trade proposals (AI can only _stage_; user clicks Accept)                                                                                                               | `service/PendingOrderService.java`                                                                |
| 12  | Research agent: plan → act → observe → validate loop, live SSE trace                                                                                                                      | `service/agent/ResearchAgentOrchestrator.java`                                                    |
| 13  | RAG knowledge base (local ONNX embeddings + Qdrant, BM25 + RRF + rerank eval harness)                                                                                                     | `backend/.../rag/`                                                                                |
| 14  | Razorpay **Test Mode** wallet top-up (HMAC-verified + idempotent webhook)                                                                                                                 | `service/WalletService.java`                                                                      |
| 15  | Redis cache-first data layer (prices 15 min, news 1 h, profiles/indicators 24 h)                                                                                                          | `backend/.../cache/`                                                                              |
| 16  | Multimodal research desk: Chart Vision, Document Analyst, Market Data and Verifier specialists; voice questions; broker screenshot import                                                 | `config/SupervisorDelegationTools.java`, `service/agent/specialist/`, `service/multimodal/`       |
| 17  | Price alerts (price above/below, daily % move, RSI(14) cross) set on the `/alerts` page or a stock page, evaluated on every Kafka price tick, live SSE toast, optional signed n8n webhook | `service/AlertEvaluationService.java`, `service/NotificationDispatcher.java`, `app/(app)/alerts/` |
| 18  | Optional Neo4j knowledge graph (related companies, company news graph)                                                                                                                    | `backend/.../graph/`                                                                              |
| 19  | Optional ML risk forecaster: LightGBM 5-day volatility, regime, portfolio VaR, `/model` page                                                                                              | `ml/`, `backend/.../ml/RiskForecastJob.java`, `service/RiskQueryService.java`                     |
| 20  | Optional strategy backtester: SMA cross, RSI band, breakout, buy-and-hold vs SPY, next-open fills with costs, `/backtest` page                                                            | `ml/quantedge_ml/backtest.py`, `service/BacktestService.java`, `app/(app)/backtest/`              |
| 21  | App shell: shadcn/ui components, collapsible sidebar, Ctrl/Cmd+K command palette, light/dark theme                                                                                        | `frontend/src/components/ui/`, `components/layout/`                                               |

## 6. My role

> `TODO: confirm` – written as if you built it solo.

- Designed the architecture (REST for writes, GraphQL for reads, SSE for push, Kafka internal-only – the rule is written in [CLAUDE.md](../CLAUDE.md) "API Design Rules").
- Built backend (Spring Boot), frontend (Next.js), database migrations, Docker/nginx/Render setup.
- Followed a strict git workflow: feature branches `phase-<n>/<name>`, Conventional Commits, Lefthook hooks, Spotless + Checkstyle.
- Used AI tooling as an accelerator but reviewed, debugged and decided the design (be ready to prove this – see [06](06-interview-question-bank.md) Q&A on AI usage).

## 7. Current status

| Item                                                                    | Status                                                                                                                                                                                          |
| ----------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Build phases 1–5 (auth, CRUD, Kafka matching, standout features, GenAI) | Implemented                                                                                                                                                                                     |
| Phase 6 (testing + DevOps)                                              | Partly: 59 backend test files / ~288 `@Test` methods (plus 18 Python tests in `ml/`), Docker + nginx + Render done; JaCoCo gate is **40%** (target 80%), GitHub Actions CI is **commented out** |
| Phase 7 (ML)                                                            | Done, reshaped: a FastAPI + LightGBM **volatility/risk** forecaster instead of the planned FinBERT / price prediction (see [docs/ml-risk-forecaster.md](../docs/ml-risk-forecaster.md))         |
| Add-ons outside the phases                                              | Razorpay wallet, price alerts (with optional n8n delivery), Neo4j knowledge graph, multimodal multi-agent research desk, strategy backtester, shadcn/ui + dark-mode UI overhaul                 |
| Live link                                                               | `TODO: confirm` – none found in the repo                                                                                                                                                        |

Repo facts (as of 2026-12-06): 347 commits on `main` (2026-08-07 → 2026-12-06), 21 tables, 28 Flyway migrations, 34 REST endpoints (2 of them SSE streams), 26 GraphQL queries, 17 REST controllers.

## 8. Related files

- Stack details → [02-technology-stack.md](02-technology-stack.md)
- Architecture diagrams → [03-architecture.md](03-architecture.md)
- Plain-English version for non-tech people → [05-non-technical-explanation.md](05-non-technical-explanation.md)

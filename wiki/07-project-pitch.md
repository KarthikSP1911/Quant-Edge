# 07 – Project Pitches (practise aloud)

> Prev: [04-technical-explanation.md](04-technical-explanation.md) · Next: [06-interview-question-bank.md](06-interview-question-bank.md)

Tips: speak slowly, one idea per sentence, pause after the hook. Don't memorise word-for-word – memorise the **order**.

---

## A. 30-second pitch (HR / elevator)

> "Hi, I'm Karthik. I built **QuantEdge**, a stock-research and practice-trading app. You get virtual money, you can research real companies, place buy and sell orders, and ask an AI assistant for help – but no real money is ever involved. I built the whole thing myself: a Next.js frontend, a Spring Boot backend with PostgreSQL, Kafka for order matching, an AI layer that can suggest trades but never place them without the user's click, and a machine-learning model that forecasts each stock's risk. It taught me how real systems handle security, concurrency and reliability, and I'm looking for a role where I can keep building like this."

**Likely follow-ups**

- "Why stocks?" → "Because trading has real engineering problems – money, timing, concurrency – and I wanted something harder than a to-do app."
- "Did you build it alone?" → _(honest, `TODO: confirm`)_ "Yes, I designed and built it. I used an AI coding assistant to speed up some work, but I made the design decisions and debugged the issues – I can walk you through any part."

---

## B. 2-minute pitch (technical round intro)

> "QuantEdge is a full-stack simulated trading platform with two AI features and an ML model. The frontend is **Next.js with TypeScript**; the backend is **Spring Boot 4 on Java 21** with **PostgreSQL** and **Flyway** migrations – 21 tables.
>
> I split the API on purpose: **REST for writes, GraphQL for reads, and Server-Sent Events for push**. Market data comes from Finnhub and others, behind a **Redis cache-first layer**, so most page loads never hit an external API.
>
> The most interesting part is the **order engine**. Market orders fill instantly. Limit and stop orders are booked in the database; a scheduler publishes price events to **Kafka**, a consumer matches them, and fills are pushed to the browser over SSE. I used a **pessimistic row lock plus a status re-check**, so a re-delivered Kafka message can't fill an order twice, and I group fills per user so two orders can't overwrite the same balance.
>
> Then the **AI layer** with Spring AI and Groq. There's a chat assistant with tools and a research agent with a plan–act–observe loop, step and time guardrails, and a RAG knowledge base in Qdrant. The key design rule is that the **LLM can only _stage_ a trade**. Executing it needs an authenticated request from a button the user clicks – so safety doesn't depend on the prompt. The research agent is a **supervisor over specialist agents** – chart vision, document analysis, market data and a verifier that checks what the vision model read against real price data.
>
> Finally, an optional **Python FastAPI service** runs a **LightGBM** model that forecasts each stock's volatility for the next week. I evaluated it **walk-forward** over 17 years against standard baselines like HAR-RV, and it beats them. The same service runs a **strategy backtester** that fills each signal at the next day's open, so a rule can't use information it wouldn't have had.
>
> For auth I used **JWT access tokens plus rotating refresh tokens in httpOnly cookies** with reuse detection. It's containerised with Docker, nginx and a Render blueprint."

**Likely follow-ups**

- "How do you avoid double-filling an order?" → row lock + `status == OPEN` re-check; explain idempotency.
- "Why Kafka for a simulation?" → decoupling + replay + I wanted hands-on streaming; honest trade-off: a simple in-process queue would also work at this scale.
- "What would you change?" → move rate limiter to Redis, add optimistic locking on the balance, real CI, raise test coverage to 80%.
- "Why predict volatility and not price?" → direction is near a coin flip; volatility clusters, so it's forecastable and checkable against strong baselines.
- "How do you know the model isn't leaking the future?" → walk-forward splits with an embargo, a test that changes future bars and checks no feature moves, and a shuffled-target run that scores R² below zero.

---

## C. 5-minute walkthrough (deep-dive round, with screen-share order)

### 0:00 – Frame it (20 s) · _show README hero + architecture SVG (`docs/images/hld.svg`)_

"QuantEdge is a modular monolith: one Spring Boot app, Next.js on the front, Postgres, Redis, Kafka and Qdrant around it."

### 0:20 – The API split (30 s) · _show `CLAUDE.md` "API Design Rules" then `schema.graphqls`_

"Writes go through REST controllers, reads through GraphQL resolvers, and push through SSE. Kafka is internal only."

### 0:50 – Auth (60 s) · _show `RefreshTokenService.java`, then `frontend/src/lib/api/client.ts`_

"Access token lives 15 minutes; the refresh token is an httpOnly cookie, stored hashed in the DB and single-use. If an old one is replayed, I revoke all of that user's sessions. On the frontend, a 401 triggers exactly one shared refresh and a retry."

### 1:50 – Order engine (90 s) · _show `OrderMatcherService.java` → `OrderTriggerEvaluator.java` → `TradeExecutedProducer.java`_

"Here's where I spent most time. The scheduler publishes prices to Kafka… `attemptFill` takes a **pessimistic lock** and re-checks `OPEN`… the event to the browser is sent **after commit**… and I group by user because the order lock doesn't protect the balance – that was a real bug I found and fixed in commit `f2235ba`."

### 3:20 – AI safety (60 s) · _show `ChatTools.placeOrder` and `PendingOrderService`, then the `PendingOrderCard` in the UI (live demo)_

"The model's `placeOrder` tool only _stages_ a row in `pending_actions`. A partial unique index allows one pending proposal per user. Execution is a separate endpoint the button calls."

### 4:20 – Research agent (30 s) · _live demo: run a research on AAPL, show the SSE trace_

"Planning turn, tool calls, observations, validation, saved report. Guardrails: 8 steps, 120 s."

### 4:50 – Close (10 s)

"There's also a multi-agent research desk and an ML risk model – happy to go into either. Next I'd add optimistic locking, Redis-backed rate limiting and turn CI back on."

**Demo safety checklist** (so nothing breaks live): backend + Postgres + Redis + Kafka up; `GROQ_API_KEY`, `FINNHUB_API_KEY` set; log in once beforehand; keep a screen recording as backup. `TODO: confirm local demo works`.

**Likely follow-ups after the 5-minute version**

- "Show me where the transaction boundary is." → `TradeExecutionService.fillExistingOrder` + `@Transactional` on `attemptFill`.
- "What if the consumer crashes after filling but before ack?" → message redelivered; re-check of `OPEN` makes it a no-op.
- "How would this scale?" → see the system-design section in [06-interview-question-bank.md](06-interview-question-bank.md).

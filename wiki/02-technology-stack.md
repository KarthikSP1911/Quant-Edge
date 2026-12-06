# 02 – Technology Stack

> Prev: [01-project-overview.md](01-project-overview.md) · Next: [03-architecture.md](03-architecture.md)

Versions come from `backend/pom.xml`, `frontend/package.json`, `ml/requirements.txt`, `docker-compose.yml`. "Why chosen" is my best reconstruction from comments in the code and commit messages – `TODO: confirm` the personal reasons.

## Frontend

| Technology                       | Layer        | What it does here                                                                                | Why chosen                                                          | Alternatives                     |
| -------------------------------- | ------------ | ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------- | -------------------------------- |
| **Next.js 16 (App Router)**      | Framework    | Pages in `frontend/src/app/`, route groups `(app)` (logged-in) and `(auth)`                      | File-based routing, SSR/standalone Docker output, industry standard | Vite + React Router, Remix       |
| **React 19 + TypeScript**        | UI           | Components in `frontend/src/components/`                                                         | Type safety for API shapes (`src/types/`)                           | Vue, Angular                     |
| **Tailwind CSS 4**               | Styling      | Utility classes, tokens in `src/styles/globals.css`                                              | Fast, consistent design tokens (colour palette in CLAUDE.md)        | CSS Modules, MUI                 |
| **TanStack Query (React Query)** | Server-state | Caching/refetching GraphQL & REST data via hooks in `src/hooks/` (`staleTime` 60 s, `Providers`) | Removes hand-written loading/cache code                             | Redux Toolkit Query, SWR         |
| **react-hook-form + zod**        | Forms        | Login/register/order forms                                                                       | Validation with little re-rendering                                 | Formik + Yup                     |
| **lightweight-charts**           | Charts       | Candlesticks / overlays (`PriceChart.tsx`, `ComparisonOverlayChart.tsx`)                         | Small, fast TradingView lib                                         | Recharts, Chart.js               |
| **react-markdown + remark-gfm**  | AI output    | Render the agent's Markdown report, chat replies                                                 | LLMs answer in Markdown                                             | dangerouslySetInnerHTML (unsafe) |
| **framer-motion, sonner**        | UX           | Animations, toast notifications (fill + risk alerts)                                             | Polished feel                                                       | CSS transitions, react-hot-toast |
| **EventSource (browser API)**    | Push         | SSE client in `src/lib/sse/`                                                                     | Native, one-way server push, auto-reconnect                         | WebSocket                        |
| **ESLint + Prettier**            | Tooling      | Lint/format (`eslint.config.mjs`, `.prettierrc.json`)                                            | Consistent code                                                     | Biome                            |

> `shadcn/ui` (Radix primitives) is installed in `frontend/src/components/ui/`, with lucide icons, a cmdk command palette (Ctrl/Cmd+K) and next-themes light/dark mode. Older custom components still use Tailwind directly with the `--color-*` tokens.

## Backend

| Technology                                     | Layer         | What it does here                                                                                                                                    | Why chosen                                                            | Alternatives                                                                           |
| ---------------------------------------------- | ------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------- | -------------------------------------------------------------------------------------- |
| **Java 21**                                    | Language      | Records, virtual threads (`Executors.newVirtualThreadPerTaskExecutor()` in `OrderMatcherService`, `Thread.ofVirtual()` in `ResearchAgentController`) | LTS, modern features                                                  | Kotlin, Node                                                                           |
| **Spring Boot 4.0.7**                          | Framework     | DI, web, security, scheduling, actuator                                                                                                              | Mature ecosystem; I wanted to learn enterprise Java                   | Quarkus, NestJS                                                                        |
| **Spring Web (MVC)**                           | REST          | 17 controllers under `controller/` for **writes**                                                                                                    | Simple request/response                                               | WebFlux                                                                                |
| **Spring for GraphQL**                         | Reads         | `schema.graphqls` + `resolver/` (26 queries)                                                                                                         | Frontend asks exactly the fields it needs (dashboard = many joins)    | REST + DTOs, tRPC                                                                      |
| **SSE (`SseEmitter`)**                         | Push          | Order fills, price/risk alerts, agent trace                                                                                                          | One-way push is enough; simpler than WebSocket                        | WebSocket, polling                                                                     |
| **Spring Security + JJWT 0.12.5**              | Auth          | Stateless JWT filter, BCrypt, Google OAuth2 client                                                                                                   | Standard, battle-tested                                               | Keycloak, Auth0, Clerk                                                                 |
| **Spring Data JPA (Hibernate)**                | ORM           | Entities in `entity/`, repositories in `repository/`                                                                                                 | Less boilerplate SQL                                                  | JDBC Template, jOOQ                                                                    |
| **Flyway**                                     | Migrations    | `db/migration/V1…V28`                                                                                                                                | Version-controlled schema; never edit applied migrations              | Liquibase                                                                              |
| **MapStruct + Lombok**                         | Boilerplate   | DTO mappers, getters/builders                                                                                                                        | Compile-time mapping, no reflection                                   | ModelMapper                                                                            |
| **Spring AOP / AspectJ**                       | Cross-cutting | `@Auditable` → `AuditAspect` writes `audit_logs`                                                                                                     | Keeps audit code out of services                                      | Manual calls, Hibernate Envers                                                         |
| **Spring Kafka**                               | Messaging     | `stock-prices` + `executed-trades` topics, manual ack                                                                                                | Decouples price sync from order matching; replay on crash             | RabbitMQ, SQS, in-process events                                                       |
| **Spring AI 2.0 (+ OpenAI-compatible client)** | GenAI         | `ChatClient`, `@Tool` methods, `ChatModel`, `ToolCallingManager`                                                                                     | One API for LLM, tools, vector store                                  | LangChain4j                                                                            |
| **Groq – `openai/gpt-oss-120b`**               | LLM           | Chat + agent reasoning; a vision model (`GROQ_VISION_MODEL`) reads charts/screenshots, Whisper (`GROQ_STT_MODEL`) transcribes voice                  | Fast, free tier, OpenAI-compatible                                    | OpenAI, Gemini, Ollama                                                                 |
| **Local ONNX `all-MiniLM-L6-v2` (384-dim)**    | Embeddings    | RAG embeddings, no external API                                                                                                                      | Groq has no embeddings endpoint (comment in `application.properties`) | OpenAI embeddings                                                                      |
| **Qdrant (Cloud)**                             | Vector DB     | `quantedge_knowledge` collection                                                                                                                     | Managed, gRPC, free tier                                              | pgvector, Pinecone                                                                     |
| **iText7 + OpenCSV**                           | Exports       | PDF / CSV                                                                                                                                            | Standard Java libs                                                    | JasperReports                                                                          |
| **Apache PDFBox 3.0.8**                        | Documents     | PDF text extraction and page rendering for the Document Analyst agent                                                                                | Plain Java, no native deps                                            | Tika, OCR services                                                                     |
| **Neo4j Java driver 5.28 (Bolt)** (optional)   | Graph         | Knowledge-graph projection behind `NEO4J_ENABLED`                                                                                                    | Plain driver keeps the dependency small and every bean flag-gated     | Spring Data Neo4j                                                                      |
| **Razorpay Java SDK**                          | Payments      | Test-mode checkout orders + signature verify                                                                                                         | Works in India, test mode free                                        | Stripe (project started on it – old column `stripe_session_id` in V17, renamed in V18) |
| **Actuator**                                   | Ops           | `/actuator/health/liveness`, custom Kafka/Redis health indicators                                                                                    | Render/Docker health checks                                           | –                                                                                      |

## Database & cache

| Technology                                                 | What it does here                                  | Why chosen                                       | Alternatives                     |
| ---------------------------------------------------------- | -------------------------------------------------- | ------------------------------------------------ | -------------------------------- |
| **PostgreSQL** (Neon hosted; `postgres:16-alpine` locally) | All permanent data – 21 tables                     | Relational, transactions, partial unique indexes | MySQL, MongoDB                   |
| **Redis via Upstash REST** (`RedisCacheClient`)            | Price/chart/news/indicator/profile cache with TTLs | Free hosted tier; REST works from anywhere       | Caffeine, Spring Cache + Lettuce |
| **Qdrant**                                                 | Vector search for RAG                              | See above                                        | pgvector                         |
| **H2** (tests only)                                        | Fast `mvn test` without Postgres                   | Speed                                            | Testcontainers for everything    |

## External APIs

| API           | Used for                                         | Limit (from CLAUDE.md) |
| ------------- | ------------------------------------------------ | ---------------------- |
| Finnhub       | Real-time quote, profile, news, basic financials | 60 req/min             |
| Twelve Data   | OHLCV candles                                    | 800 req/day            |
| Alpha Vantage | Technical indicators (SMA, RSI)                  | 25 req/day             |
| Groq          | LLM, vision, speech-to-text (shared budget)      | 30 req/min             |
| Google OAuth2 | Social login                                     | –                      |
| Razorpay      | Test payments                                    | –                      |

## Optional add-ons

| Technology                                | What it does here                                                               | Why chosen                                                                             | Alternatives                |
| ----------------------------------------- | ------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------- | --------------------------- |
| **n8n Community Edition** (`N8N_ENABLED`) | Delivers price-alert notifications (email/Telegram/Slack) from a signed webhook | Channels are configured in a UI, not code; the backend only sends one HMAC-signed POST | Direct SMTP/Slack SDK calls |
| **Neo4j 5 Community** (`NEO4J_ENABLED`)   | Company/Sector/News/ResearchNote graph, rebuildable from Postgres               | Relationship queries ("related companies") are natural in Cypher                       | Recursive SQL CTEs          |
| **Python 3.11 + FastAPI** (`ML_ENABLED`)  | Stateless `ml/` service: risk model + backtest engine                           | The ML ecosystem is in Python; FastAPI is small and typed                              | ONNX model inside the JVM   |
| **LightGBM 4** (+ pandas, numpy)          | 5-day volatility forecast, TreeSHAP explanations; pandas runs the backtests     | Strong on tabular data, trains in seconds on CPU, built-in exact SHAP                  | XGBoost, GARCH, HAR-RV      |

## Dev tools

| Tool                                             | Purpose                                                                                                         |
| ------------------------------------------------ | --------------------------------------------------------------------------------------------------------------- |
| **Lefthook** (`lefthook.yml`)                    | pre-commit: ESLint/Prettier/Spotless; commit-msg: commitlint; pre-push: backend tests + frontend lint/typecheck |
| **commitlint** (`commitlint.config.js`)          | Conventional Commits                                                                                            |
| **Spotless (palantir-java-format) + Checkstyle** | Java style gates in `mvn verify`                                                                                |
| **JaCoCo**                                       | Coverage gate (currently 40%, TODO raise to 80%)                                                                |
| **JUnit 5, Mockito, Testcontainers**             | Unit + integration tests                                                                                        |
| **pytest**                                       | ML service API, feature and backtest tests (`ml/tests/`)                                                        |
| **Git**                                          | Branch-per-feature, `--no-ff` merges                                                                            |

## Deployment

| Technology                                                             | Role                                                                                                                                     | Why                                                                        | Alternatives    |
| ---------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------- | --------------- |
| **Docker (multi-stage)** – `backend/Dockerfile`, `frontend/Dockerfile` | Small non-root images (JRE alpine, Next standalone)                                                                                      | Reproducible                                                               | Buildpacks      |
| **Docker Compose**                                                     | Local stack: Postgres, Redis (+ `redis-http` shim), Zookeeper, Kafka, n8n, Neo4j, ML service, backend, frontend, nginx (`local` profile) | One command                                                                | Kubernetes      |
| **nginx** (`nginx/nginx.conf`)                                         | Single-origin reverse proxy → cookies stay first-party; SSE buffering off                                                                | Avoid CORS and SameSite problems                                           | Traefik, Caddy  |
| **Render Blueprint** (`render.yaml`)                                   | Hosted deploy of 3 services (backend, frontend, optional ML)                                                                             | Simple; Starter plan because free plan sleeps and kills SSE/Kafka consumer | Railway, Fly.io |
| **Neon / Upstash / Aiven / Qdrant Cloud**                              | Managed Postgres / Redis / Kafka / vectors                                                                                               | Free tiers                                                                 | Self-hosting    |

## Doc mismatches to know about (interviewers may spot them)

These were fixed in the docs on 2026-12-05 and 2026-12-06, but interviewers reading an older copy may spot them:

- CLAUDE.md used to say "Spring Boot 3.x", "Java 17+" and "KRaft, no Zookeeper". The code uses **Spring Boot 4.0.7** on **Java 21**, and the local `docker-compose.yml` runs Kafka with **ZooKeeper** (hosted Kafka is Aiven).
- README used to say pending trades are "in-memory"; the code stores them in the `pending_actions` table (`PendingOrderService` + migration V21).
- Older docs said price alerts were backend + API only. There is now an `/alerts` page, and stock pages can create alerts too.
- Older docs said shadcn/ui wasn't installed and the app had a top nav and a light theme only. It now uses shadcn/ui, a collapsible sidebar, a Ctrl/Cmd+K command palette and light/dark themes.

See also: [03-architecture.md](03-architecture.md), [06-interview-question-bank.md](06-interview-question-bank.md) (tech-stack section).

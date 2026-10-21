# 02 – Technology Stack

> Prev: [01-project-overview.md](01-project-overview.md) · Next: [03-architecture.md](03-architecture.md)

Versions come from `backend/pom.xml`, `frontend/package.json`, `docker-compose.yml`. "Why chosen" is my best reconstruction from comments in the code and commit messages – `TODO: confirm` the personal reasons.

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
| **framer-motion, sonner**        | UX           | Animations, toast notifications (fill alerts)                                                    | Polished feel                                                       | CSS transitions, react-hot-toast |
| **EventSource (browser API)**    | Push         | SSE client in `src/lib/sse/`                                                                     | Native, one-way server push, auto-reconnect                         | WebSocket                        |
| **ESLint + Prettier**            | Tooling      | Lint/format (`eslint.config.mjs`, `.prettierrc.json`)                                            | Consistent code                                                     | Biome                            |

> `shadcn/ui` is listed in CLAUDE.md but is **not** in `frontend/package.json` – don't claim it. `TODO: confirm`

## Backend

| Technology                                     | Layer         | What it does here                                                                                                                                    | Why chosen                                                            | Alternatives                                                                           |
| ---------------------------------------------- | ------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------- | -------------------------------------------------------------------------------------- |
| **Java 21**                                    | Language      | Records, virtual threads (`Executors.newVirtualThreadPerTaskExecutor()` in `OrderMatcherService`, `Thread.ofVirtual()` in `ResearchAgentController`) | LTS, modern features                                                  | Kotlin, Node                                                                           |
| **Spring Boot 4.0.7**                          | Framework     | DI, web, security, scheduling, actuator                                                                                                              | Mature ecosystem; I wanted to learn enterprise Java                   | Quarkus, NestJS                                                                        |
| **Spring Web (MVC)**                           | REST          | 10 controllers under `controller/` for **writes**                                                                                                    | Simple request/response                                               | WebFlux                                                                                |
| **Spring for GraphQL**                         | Reads         | `schema.graphqls` + `resolver/` (16 queries)                                                                                                         | Frontend asks exactly the fields it needs (dashboard = many joins)    | REST + DTOs, tRPC                                                                      |
| **SSE (`SseEmitter`)**                         | Push          | Order fills, agent trace                                                                                                                             | One-way push is enough; simpler than WebSocket                        | WebSocket, polling                                                                     |
| **Spring Security + JJWT 0.12.5**              | Auth          | Stateless JWT filter, BCrypt, Google OAuth2 client                                                                                                   | Standard, battle-tested                                               | Keycloak, Auth0, Clerk                                                                 |
| **Spring Data JPA (Hibernate)**                | ORM           | Entities in `entity/`, repositories in `repository/`                                                                                                 | Less boilerplate SQL                                                  | JDBC Template, jOOQ                                                                    |
| **Flyway**                                     | Migrations    | `db/migration/V1…V21`                                                                                                                                | Version-controlled schema; never edit applied migrations              | Liquibase                                                                              |
| **MapStruct + Lombok**                         | Boilerplate   | DTO mappers, getters/builders                                                                                                                        | Compile-time mapping, no reflection                                   | ModelMapper                                                                            |
| **Spring AOP / AspectJ**                       | Cross-cutting | `@Auditable` → `AuditAspect` writes `audit_logs`                                                                                                     | Keeps audit code out of services                                      | Manual calls, Hibernate Envers                                                         |
| **Spring Kafka**                               | Messaging     | `stock-prices` + `executed-trades` topics, manual ack                                                                                                | Decouples price sync from order matching; replay on crash             | RabbitMQ, SQS, in-process events                                                       |
| **Spring AI 2.0 (+ OpenAI-compatible client)** | GenAI         | `ChatClient`, `@Tool` methods, `ChatModel`, `ToolCallingManager`                                                                                     | One API for LLM, tools, vector store                                  | LangChain4j                                                                            |
| **Groq – `openai/gpt-oss-120b`**               | LLM           | Chat + agent reasoning                                                                                                                               | Fast, free tier, OpenAI-compatible                                    | OpenAI, Gemini, Ollama                                                                 |
| **Local ONNX `all-MiniLM-L6-v2` (384-dim)**    | Embeddings    | RAG embeddings, no external API                                                                                                                      | Groq has no embeddings endpoint (comment in `application.properties`) | OpenAI embeddings                                                                      |
| **Qdrant (Cloud)**                             | Vector DB     | `quantedge_knowledge` collection                                                                                                                     | Managed, gRPC, free tier                                              | pgvector, Pinecone                                                                     |
| **iText7 + OpenCSV**                           | Exports       | PDF / CSV                                                                                                                                            | Standard Java libs                                                    | JasperReports                                                                          |
| **Razorpay Java SDK**                          | Payments      | Test-mode checkout orders + signature verify                                                                                                         | Works in India, test mode free                                        | Stripe (project started on it – old column `stripe_session_id` in V17, renamed in V18) |
| **Actuator**                                   | Ops           | `/actuator/health/liveness`, custom Kafka/Redis health indicators                                                                                    | Render/Docker health checks                                           | –                                                                                      |

## Database & cache

| Technology                                                 | What it does here                                  | Why chosen                                       | Alternatives                     |
| ---------------------------------------------------------- | -------------------------------------------------- | ------------------------------------------------ | -------------------------------- |
| **PostgreSQL** (Neon hosted; `postgres:16-alpine` locally) | All permanent data – 15 tables                     | Relational, transactions, partial unique indexes | MySQL, MongoDB                   |
| **Redis via Upstash REST** (`RedisCacheClient`)            | Price/chart/news/indicator/profile cache with TTLs | Free hosted tier; REST works from anywhere       | Caffeine, Spring Cache + Lettuce |
| **Qdrant**                                                 | Vector search for RAG                              | See above                                        | pgvector                         |
| **H2** (tests only)                                        | Fast `mvn test` without Postgres                   | Speed                                            | Testcontainers for everything    |

## External APIs

| API           | Used for                                         | Limit (from CLAUDE.md) |
| ------------- | ------------------------------------------------ | ---------------------- |
| Finnhub       | Real-time quote, profile, news, basic financials | 60 req/min             |
| Twelve Data   | OHLCV candles                                    | 800 req/day            |
| Alpha Vantage | Technical indicators (SMA, RSI)                  | 25 req/day             |
| Groq          | LLM                                              | 30 req/min             |
| Google OAuth2 | Social login                                     | –                      |
| Razorpay      | Test payments                                    | –                      |

## Dev tools

| Tool                                             | Purpose                                                                                                         |
| ------------------------------------------------ | --------------------------------------------------------------------------------------------------------------- |
| **Lefthook** (`lefthook.yml`)                    | pre-commit: ESLint/Prettier/Spotless; commit-msg: commitlint; pre-push: backend tests + frontend lint/typecheck |
| **commitlint** (`commitlint.config.js`)          | Conventional Commits                                                                                            |
| **Spotless (palantir-java-format) + Checkstyle** | Java style gates in `mvn verify`                                                                                |
| **JaCoCo**                                       | Coverage gate (currently 40%, TODO raise to 80%)                                                                |
| **JUnit 5, Mockito, Testcontainers**             | Unit + integration tests                                                                                        |
| **Git**                                          | Branch-per-feature, `--no-ff` merges                                                                            |

## Deployment

| Technology                                                             | Role                                                                                                             | Why                                                                        | Alternatives    |
| ---------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------- | --------------- |
| **Docker (multi-stage)** – `backend/Dockerfile`, `frontend/Dockerfile` | Small non-root images (JRE alpine, Next standalone)                                                              | Reproducible                                                               | Buildpacks      |
| **Docker Compose**                                                     | Local stack: Postgres, Redis (+ `redis-http` shim), Zookeeper, Kafka, backend, frontend, nginx (`local` profile) | One command                                                                | Kubernetes      |
| **nginx** (`nginx/nginx.conf`)                                         | Single-origin reverse proxy → cookies stay first-party; SSE buffering off                                        | Avoid CORS and SameSite problems                                           | Traefik, Caddy  |
| **Render Blueprint** (`render.yaml`)                                   | Hosted deploy of 2 services                                                                                      | Simple; Starter plan because free plan sleeps and kills SSE/Kafka consumer | Railway, Fly.io |
| **Neon / Upstash / Aiven / Qdrant Cloud**                              | Managed Postgres / Redis / Kafka / vectors                                                                       | Free tiers                                                                 | Self-hosting    |

## Doc mismatches to know about (interviewers may spot them)

- CLAUDE.md says "Java 17+", "KRaft, no Zookeeper", "14 tables"; the code uses **Java 21**, `docker-compose.yml` runs **Zookeeper**, and there are **15 tables**.
- README says pending trades are "in-memory"; the code stores them in the `pending_actions` table (`PendingOrderService` + migration V21). The code is right.

See also: [03-architecture.md](03-architecture.md), [06-interview-question-bank.md](06-interview-question-bank.md) (tech-stack section).

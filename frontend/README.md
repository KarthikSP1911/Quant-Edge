# QuantEdge frontend

The Next.js 16 (App Router) UI for QuantEdge: TypeScript, Tailwind CSS 4, TanStack
React Query and TradingView Lightweight Charts. It is almost entirely client components that talk
to the Spring Boot backend over GraphQL (reads), REST (writes) and SSE (push). The project
overview, architecture and API rules are in the [root README](../README.md).

## Run it

```bash
npm install
npm run dev        # http://localhost:3000, Turbopack; expects the backend on :8080
```

| Script              | What it does                                         |
| ------------------- | ---------------------------------------------------- |
| `npm run dev`       | Dev server with Turbopack                            |
| `npm run build`     | Production build (`output: 'standalone'` for Docker) |
| `npm run start`     | Serve the production build                           |
| `npm run lint`      | ESLint (`eslint.config.mjs`)                         |
| `npm run typecheck` | `tsc --noEmit`                                       |

The pre-push hook runs `lint` and `typecheck`; the pre-commit hook runs ESLint and Prettier
(`.prettierrc.json`) on staged files.

## Environment variables

All of these are read at **build time**, so changing one needs a rebuild.

| Variable                         | Used for                                                                                                                                      |
| -------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| `BACKEND_URL`                    | Server-side. When set, `next.config.ts` rewrites `/api/*` and `/graphql` to the backend so the refresh cookie stays first-party (split hosts) |
| `NEXT_PUBLIC_API_URL`            | Base URL for API calls. Empty behind nginx or the rewrites, so calls are relative                                                             |
| `NEXT_PUBLIC_DIRECT_BACKEND_URL` | SSE streams and Google sign-in, which go straight to the backend instead of through a proxy                                                   |
| `NEXT_PUBLIC_RAZORPAY_KEY_ID`    | Razorpay Checkout.js key (Test Mode) for wallet top-ups                                                                                       |

The proxied requests allow 180 s (Groq-backed chat and research) and 12 MB bodies (multimodal
uploads); both are set in `next.config.ts`. See [docs/deploy.md](../docs/deploy.md) for how these
fit together on each host.

## Routes

| Route                     | Page                                                                                                                                       |
| ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| `/`                       | Landing page                                                                                                                               |
| `/login`, `/register`     | Email/password and Google sign-in                                                                                                          |
| `/oauth2/callback`        | Finishes Google sign-in by exchanging the one-time code                                                                                    |
| `/dashboard`              | Balance, allocation, holdings and watchlist previews, exports, portfolio risk card (when ML is on)                                         |
| `/companies`              | Company list                                                                                                                               |
| `/stocks/[symbol]`        | Quote, chart with indicators ("Ask about this chart"), trade buttons, "Set alert", research notes, risk forecast card                      |
| `/portfolio`              | Holdings, exports, import from a broker screenshot                                                                                         |
| `/portfolio/time-machine` | Portfolio replayed as of a past date                                                                                                       |
| `/orders`                 | Open, filled and historical orders                                                                                                         |
| `/watchlist`              | Watchlist with live quotes and a "Rank by AI forecast risk" toggle                                                                         |
| `/alerts`                 | Create, pause and delete price, daily-move and RSI-cross alerts; fired alerts arrive as toasts                                             |
| `/compare`                | Side-by-side comparison of 2–3 stocks                                                                                                      |
| `/research`               | Research workspace: agent runs with attachments, voice input and the live multi-agent trace, saved notes, comparison and time machine tabs |
| `/chat`                   | AI chat assistant with file attachments and the trade-proposal card                                                                        |
| `/activity`               | Audit log timeline                                                                                                                         |
| `/wallet`                 | Razorpay Test Mode top-up and transaction history                                                                                          |
| `/model`                  | ML risk model card: evaluation, plots and live tracking                                                                                    |

Pages under `(app)` share the signed-in layout; `(auth)` holds the sign-in pages.

**Not in the UI yet:** price alerts. The backend has them (`POST/PUT/DELETE /api/alerts`, the
`alerts` GraphQL query, and an `alert-fired` event on the per-user SSE stream), but no page creates
alerts or listens for `alert-fired` today.

## Layout of `src/`

| Folder          | What's in it                                                                                                                  |
| --------------- | ----------------------------------------------------------------------------------------------------------------------------- |
| `app/`          | Routes (App Router)                                                                                                           |
| `components/`   | Feature folders (`dashboard`, `stocks`, `trade`, `research`, `chat`, `multimodal`, `risk`, …), `layout/`, `shared/` and `ui/` |
| `hooks/`        | One React Query hook per feature (`useDashboard`, `useOrders`, `useRisk`, `useOrderStream`, …)                                |
| `lib/graphql/`  | GraphQL client and one query module per feature                                                                               |
| `lib/api/`      | REST calls (orders, chat, research, exports, wallet, multimodal uploads)                                                      |
| `lib/sse/`      | SSE client and the per-user stream. Handles `order-fill` and `risk-alert`                                                     |
| `lib/auth/`     | Access token handling and refresh                                                                                             |
| `lib/razorpay/` | Checkout.js loader                                                                                                            |
| `types/`        | Shared TypeScript types                                                                                                       |
| `styles/`       | Global styles                                                                                                                 |

## Conventions

- Reads use GraphQL, writes use REST and live updates use SSE. Never add a REST read where a
  GraphQL query belongs.
- Design tokens (Inter, light theme, accent `#2563EB`, profit `#16A34A`, loss `#DC2626`) are listed
  in the root [CLAUDE.md](../CLAUDE.md).
- This Next.js version differs from older releases. `CLAUDE.md` in this folder points coding agents
  at the bundled docs in `node_modules/next/dist/docs/`.

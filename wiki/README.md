# QuantEdge Interview Wiki

A study kit for explaining **QuantEdge** (AI-powered stock research and simulated trading platform) in fresher full-stack / Java interviews. Everything is based on the real code in this repo; guesses are marked `TODO: confirm`. Repo counts were last refreshed on 2026-12-06 (21 tables, 28 migrations, 34 REST endpoints, 26 GraphQL queries, 347 commits) and now cover the multi-agent research desk, price alerts, the Neo4j graph, the ML risk forecaster, the strategy backtester and the shadcn/ui + dark-mode UI.

## Files

| #   | File                                                               | What's inside                                                          |
| --- | ------------------------------------------------------------------ | ---------------------------------------------------------------------- |
| 01  | [01-project-overview.md](01-project-overview.md)                   | Problem, solution, users, features, role, status                       |
| 02  | [02-technology-stack.md](02-technology-stack.md)                   | Every technology: what, why, alternatives                              |
| 03  | [03-architecture.md](03-architecture.md)                           | Mermaid diagrams (architecture, request, auth, ER) + annotated folders |
| 04  | [04-technical-explanation.md](04-technical-explanation.md)         | Module walkthrough with code, flows, concepts to revise                |
| 05  | [05-non-technical-explanation.md](05-non-technical-explanation.md) | Plain-English version with analogies                                   |
| 06  | [06-interview-question-bank.md](06-interview-question-bank.md)     | 66 Q&As with follow-ups and red flags                                  |
| 07  | [07-project-pitch.md](07-project-pitch.md)                         | 30-second, 2-minute and 5-minute pitches                               |
| 08  | [08-revision-cheatsheet.md](08-revision-cheatsheet.md)             | One-page skim before the interview                                     |
| 09  | [09-mock-interview-prompt.md](09-mock-interview-prompt.md)         | Paste-into-any-AI mock interview                                       |

## Suggested reading order

**01 → 02 → 03 → 05 → 04 → 07 → 06 → 08**

Then practise with **[09-mock-interview-prompt.md](09-mock-interview-prompt.md)** (paste the wiki files into the AI first).

## Before you rely on this: things only you can confirm

- Solo vs team, and how much of the code you wrote vs. reviewed with an AI assistant (see Q T9 in file 06).
- Whether there is a live deployment link.
- Your personal reasons for choosing the stack and the project.
- That the three "challenge" stories (concurrency, auth hardening, Groq/Maven issues) match your memory.
- Search all files for `TODO: confirm` to find every item.

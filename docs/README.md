# QuantEdge documentation

Start with the [project README](../README.md) for the overview, architecture diagrams and
quickstart. The docs below go deeper on one topic each.

## Build and run

| Doc                                            | Read it when you want to…                                                                     |
| ---------------------------------------------- | --------------------------------------------------------------------------------------------- |
| [docker.md](docker.md)                         | Run the whole stack locally with Docker Compose, and understand its profiles                  |
| [nginx.md](nginx.md)                           | Serve everything from one origin on a single host, add TLS, or debug proxy issues             |
| [deploy.md](deploy.md)                         | Deploy to Render (or any Docker host) as separate services, including the optional ML service |
| [../frontend/README.md](../frontend/README.md) | Work on the Next.js app: routes, folders, scripts, build-time env vars                        |
| [../ml/README.md](../ml/README.md)             | Retrain the risk model or run the ML service (risk forecasts and backtests) on its own        |

## API

| Doc                                | What's in it                                                                                                                                         |
| ---------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- |
| [api-contract.md](api-contract.md) | Every REST endpoint, GraphQL query and SSE event with its auth rule, then detailed contracts for the audit log, comparison, time machine and exports |

## Optional features and their design

Each add-on is off by default (multimodal is on) and has its own section in the README.

| Feature                         | Flag                 | Doc                                                                                                    |
| ------------------------------- | -------------------- | ------------------------------------------------------------------------------------------------------ |
| Price-alert notifications (n8n) | `N8N_ENABLED`        | [n8n-setup.md](n8n-setup.md), decisions in [integration-decisions.md](integration-decisions.md) Part B |
| Knowledge graph (Neo4j)         | `NEO4J_ENABLED`      | [integration-decisions.md](integration-decisions.md) Part A                                            |
| Multimodal multi-agent research | `MULTIMODAL_ENABLED` | [integration-decisions.md](integration-decisions.md) Part C                                            |
| ML risk forecaster              | `ML_ENABLED`         | [ml-risk-forecaster.md](ml-risk-forecaster.md)                                                         |
| Strategy backtester             | `ML_ENABLED`         | [strategy-backtester.md](strategy-backtester.md)                                                       |

## Contributing

- [../CLAUDE.md](../CLAUDE.md) — the project's working rules: API style, data strategy, git
  workflow, commit scopes, and which files to update together.
- [../.claude/skills/setup/SKILL.md](../.claude/skills/setup/SKILL.md) — first-time setup and git
  hooks.

## Interview study kit

[../wiki/README.md](../wiki/README.md) explains the project for interviews: overview, stack,
architecture, a question bank and pitches.

## Images

`images/hero-preview.png` is the README hero screenshot. `images/hld.svg` is the high-level
architecture drawing at the top of the README; it shows the core services only, not the optional
add-ons.

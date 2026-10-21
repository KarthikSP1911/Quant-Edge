# Integration decisions: Neo4j knowledge graph

Decisions made implementing the Neo4j integration, with alternatives considered and why. It sits
behind a feature flag (`NEO4J_ENABLED`, default off) and fails safe: nothing existing depends on
it being up.

_(The n8n price-alert integration was implemented on a separate branch,
`feature/n8n-price-alerts`, with its own `docs/integration-decisions.md` covering Part B. The two
will need reconciling into one file when both branches merge.)_

## A1 — Model and infrastructure

- **Plain Neo4j Java driver (`org.neo4j.driver:neo4j-java-driver`), not Spring Data Neo4j.** A web
  search for Spring Data Neo4j's Spring Boot 4 compatibility turned up no release notes,
  dependency-management reference, or compatibility matrix confirming support for Boot 4 (the
  current `spring-boot-starter-parent` version in `backend/pom.xml:8`) - only outdated Boot 2.x
  pairings. Given explicit instructions not to guess on library compatibility, and that
  `GraphQueryService`'s design (parameterized Cypher only, no entity mapping) doesn't need an OGM
  anyway, the plain driver sidesteps the unconfirmed compatibility question entirely. Pinned to
  `5.28.4` - the 5.x line, matched to the `neo4j:5.26-community` server image pinned below, rather
  than the newer-but-unconfirmed 6.x line a search surfaced with inconsistent version/date
  evidence. Verify the exact patch version against Maven Central before relying on it in
  production.
- **Neo4j server image: `neo4j:5.26-community`, not a `2026.x` calendar-versioned tag.** A search
  confirmed Neo4j moved to calendar-based versioning (`2026.x`) with at least one documented
  breaking change (unsupported base images from `2026.05` onward) - for a project with no live
  credentials to validate against, the well-established 5.x Community (GPLv3, free) line is the
  safer pin. `docker-compose.yml`'s `neo4j` service is `local` profile only, bound to
  `127.0.0.1:7474`/`7687` (not exposed beyond the host, consistent with the n8n integration's
  "minimal exposure" treatment on its own branch).
- **Every bean in `GraphConfig` is individually `@ConditionalOnProperty("neo4j.enabled")`**, not
  just the configuration class - this is what makes `Optional<GraphSyncService>`/
  `Optional<GraphQueryService>` injection elsewhere resolve to empty (not merely an unused bean)
  when disabled, so no Bolt connection is ever attempted. `GraphSchemaInitializer` runs its
  idempotent `CREATE CONSTRAINT IF NOT EXISTS`/`CREATE INDEX IF NOT EXISTS` statements once via
  `@PostConstruct`, on every boot - there is no migration ledger for the graph, matching "a
  derived projection that can be dropped and rebuilt."
- **Render Blueprint defines no Neo4j service**, same reasoning as n8n's Blueprint treatment:
  `render.yaml` points `NEO4J_URI` at an external instance (documented option: Neo4j AuraDB Free)
  rather than guessing at a workable containerized shape for Render's web-service plans.

## A2 — Sync (write side)

- **`GraphSyncService` methods never throw** - each wraps its own `MERGE`-only Cypher in a
  try/catch that logs and returns, so a graph failure can never fail the Postgres/Qdrant write
  it's piggybacking on (`NewsIngestionService.ingestIfNew`,
  `ResearchAgentOrchestrator`'s report-save step). Callers only need an
  `Optional<GraphSyncService>.ifPresent(...)` check for the disabled case; they don't need their
  own try/catch around it.
- **`Company`/`Sector` nodes are synced from two places, not one**: inside
  `NewsIngestionService.syncAll()` (before that company's news, since `upsertNewsArticle`'s
  `MATCH (c:Company)` needs the node to already exist) and again at research-note-save time in
  `ResearchAgentOrchestrator` (since a note's company might not have gone through a news sync yet
  - e.g. before `NewsSyncScheduler`'s first run of the day). Both are idempotent `MERGE`s, so the
    duplication is cheap and closes a real bootstrapping gap rather than being speculative.
- **Relationship names taken directly from the task's own example** (`IN_SECTOR`, `MENTIONS`,
  `ABOUT`): `Company-[:IN_SECTOR]->Sector`, `ResearchNote-[:MENTIONS]->Company`,
  `NewsArticle-[:ABOUT]->Company`. No NLP/entity-extraction was added to find additional
  relationships (e.g. companies mentioned _within_ a note's or article's text) - there's no
  existing extraction pipeline for that, and building one was out of scope for this task.
- **Backfill (`GraphBackfillService`) only rebuilds `Company`/`Sector`/`ResearchNote`.**
  `NewsArticle` nodes have no permanent Postgres table to rebuild from - news content lives in
  Qdrant, populated incrementally by the live ingestion hook. Re-walking Qdrant to backfill
  `NewsArticle` nodes would be a reasonable follow-up but wasn't what "rebuilds the graph from
  Postgres" asked for.
- **Admin gate reuses the existing `AccessDeniedException` pattern** already in
  `ResearchAgentController.java:46`, rather than introducing `@PreAuthorize`/method security
  wiring that doesn't exist anywhere else in this codebase - a plain `user.getRole() != ADMIN`
  check in `GraphBackfillController` is the minimal, consistent-with-precedent choice.

## A3 — Read side

- **The variable-length path's depth bound is a validated, clamped `int` interpolated via
  `String.format`, not a bind parameter.** Neo4j's Cypher grammar does not accept a query
  parameter for a variable-length relationship pattern's range (`[*1..$n]` is a syntax error - the
  bounds must be literal integers). `GraphQueryService.relatedCompanies` clamps `depth` to
  `[1, maxDepth]` _before_ formatting it into the query text, so this is not a parameterization
  gap: it is never a string built from caller input, only a bounded integer. `symbol` and `limit`
  remain real bind parameters.
- **`RelatedCompany`/`NewsGraphEntry` are flat, self-contained GraphQL types** (`symbol`/`name`,
  not a nested `Company!`), so resolving them needs no extra Postgres round-trip per result - the
  Neo4j query already has everything the response needs.
- **`GraphResolver` is always registered** (unconditional `@Controller`), unlike
  `GraphQueryService` itself (conditional bean) - it takes `Optional<GraphQueryService>` and
  returns an empty list when absent. This is what keeps `relatedCompanies`/`companyNewsGraph`
  resolvable in the GraphQL schema regardless of the flag, rather than producing a schema
  validation error at startup when the flag is off.
- **Graph expansion in `KnowledgeBaseService` is wired into `ResearchAgentTools.queryKnowledgeBase`
  only, not `ChatTools.queryKnowledgeBase`.** The research agent's run is scoped to one symbol for
  its whole lifetime (`ResearchAgentOrchestrator.runResearch(user, symbol, ...)`), threaded into
  the tool via Spring AI's `ToolContext` (the same mechanism `AgentProposalTools` already uses for
  `user`/`agentRun` - the model never sees or supplies it). The chat agent has no equivalent
  per-session symbol scope to expand from, so forcing a `symbol` parameter onto its tool's
  LLM-facing contract would be a larger, unrelated change than this task asked for.
- **`denseSearchWithGraphExpansion` re-uses the existing overfetched candidate pool** (one extra
  `denseSearch` call at the configured multiplier) rather than issuing new, graph-targeted Qdrant
  queries per related symbol - it only lets back in chunks that already scored within the wider
  pool but were trimmed by `topK`, capped at `GRAPH_EXPANSION_SLOTS` (3) additional chunks. This
  keeps the mechanism simple enough to reason about without having been able to validate it live.
- **Could not run `rag/eval/EvalRunner` with and without graph expansion to produce before/after
  Recall@K/MRR numbers**, as the task asked. This environment has no live `QDRANT_URL`/
  `QDRANT_API_KEY`/`GROQ_API_KEY`/`NEO4J_*` credentials to run that comparison. `EvalRunner.java`
  and its `RetrievalRequest` record were deliberately left untouched (no new parameter added to
  that record, no change to its existing call sites) rather than risk the working, already-tuned
  eval harness on an unvalidated change. `quantedge.rag.graph-expansion.enabled` defaults to
  `false` and must stay there until someone with live credentials runs that comparison and
  confirms a measurable improvement - this was not assumed or fabricated.

## A4 — Tests

- **`GraphSyncAndQueryIT` instantiates `GraphSyncService`/`GraphQueryService`/
  `GraphSchemaInitializer` directly against a Testcontainers `Neo4jContainer`, with no Spring
  context** - these are plain classes over a `Driver`, so a full `@SpringBootTest` (which would
  also need Postgres/Kafka/Qdrant per the existing `*IT.java` convention) isn't necessary and
  would only slow the test down.
- **Could not execute `GraphSyncAndQueryIT` (or confirm the pre-existing `*IT.java` Testcontainers
  suite still passes) in this environment - Docker is not running here** (`docker ps` fails to
  connect to the daemon). The test compiles successfully (`mvn test-compile`) and follows this
  repo's existing Testcontainers conventions, but has not been executed. This is the same
  constraint the project's existing Postgres/Kafka `*IT.java` tests are already under in any
  Docker-less environment - not a gap specific to this change - but it means the sync
  idempotency/owner-scoping/read-output assertions in that file are unverified until run somewhere
  with Docker available.
- **`GraphBackfillServiceTest` (pure Mockito, runs under `mvn test`) and the app's full context-load
  test (`BackendApplicationTests`) both passed** with `NEO4J_ENABLED` unset (defaults `false`),
  confirming the app starts and the existing test suite is unaffected by every bean in
  `GraphConfig` being conditional.

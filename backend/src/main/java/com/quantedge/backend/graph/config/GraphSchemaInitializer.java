package com.quantedge.backend.graph.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;

/**
 * Idempotent uniqueness constraints/indexes for the knowledge graph, applied once at startup
 * (when {@code neo4j.enabled=true}). {@code CREATE CONSTRAINT IF NOT EXISTS} is safe to run on
 * every boot - it's a no-op once the constraint already exists, matching the broader "Neo4j is a
 * derived projection that can be dropped and rebuilt" design: there's no migration ledger to
 * track here, just idempotent statements re-applied each time.
 */
@Slf4j
public class GraphSchemaInitializer {

    private final Driver driver;

    public GraphSchemaInitializer(Driver driver) {
        this.driver = driver;
    }

    @PostConstruct
    public void initialize() {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run("CREATE CONSTRAINT company_symbol_unique IF NOT EXISTS "
                        + "FOR (c:Company) REQUIRE c.symbol IS UNIQUE");
                tx.run("CREATE CONSTRAINT sector_name_unique IF NOT EXISTS "
                        + "FOR (s:Sector) REQUIRE s.name IS UNIQUE");
                tx.run("CREATE CONSTRAINT news_article_doc_id_unique IF NOT EXISTS "
                        + "FOR (n:NewsArticle) REQUIRE n.docId IS UNIQUE");
                tx.run("CREATE CONSTRAINT research_note_id_unique IF NOT EXISTS "
                        + "FOR (r:ResearchNote) REQUIRE r.id IS UNIQUE");
                tx.run("CREATE INDEX research_note_owner_id IF NOT EXISTS " + "FOR (r:ResearchNote) ON (r.ownerId)");
                return null;
            });
            log.info("Neo4j graph schema constraints/indexes verified");
        } catch (Exception ex) {
            // Startup should never hard-fail because the graph's schema setup hiccuped - the
            // feature degrades (sync/query calls will themselves fail safe) rather than taking
            // the whole app down with it.
            log.warn(
                    "Failed to initialize Neo4j graph schema; graph features may misbehave until this is resolved", ex);
        }
    }
}

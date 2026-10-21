package com.quantedge.backend.graph;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.ResearchNote;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;

/**
 * Write side of the knowledge graph: idempotent {@code MERGE}-only Cypher, never a destructive
 * statement outside {@link #deleteResearchNote}. Postgres stays the source of truth for every
 * field written here - a failure in any method is caught and logged, never propagated, so a
 * graph outage can never fail the Postgres/Qdrant write it's piggybacking on (news ingestion, a
 * research note save, ...). {@code ResearchNote} nodes carry {@code ownerId} so every read
 * against them can be scoped to the owning user - see {@link GraphQueryService}.
 */
@Slf4j
public class GraphSyncService {

    private final Driver driver;

    public GraphSyncService(Driver driver) {
        this.driver = driver;
    }

    public void upsertCompanyWithSector(Company company) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run(
                        "MERGE (c:Company {symbol: $symbol}) "
                                + "SET c.name = $name, c.industry = $industry, c.exchange = $exchange "
                                + "MERGE (s:Sector {name: $sector}) "
                                + "MERGE (c)-[:IN_SECTOR]->(s)",
                        Map.of(
                                "symbol", company.getSymbol(),
                                "name", company.getName(),
                                "industry", company.getIndustry() == null ? "" : company.getIndustry(),
                                "exchange", company.getExchange() == null ? "" : company.getExchange(),
                                "sector", company.getSector() == null ? "Unknown" : company.getSector()));
                return null;
            });
        } catch (Exception ex) {
            log.warn("Graph sync failed for company symbol={}", company.getSymbol(), ex);
        }
    }

    /** {@code symbol} must already exist as a {@code Company} node; if not, the article node is still written. */
    public void upsertNewsArticle(
            String docId, String symbol, String title, String source, String url, Instant publishedAt) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run(
                        "MERGE (n:NewsArticle {docId: $docId}) "
                                + "SET n.title = $title, n.source = $source, n.url = $url, "
                                + "    n.publishedAt = $publishedAt "
                                + "WITH n "
                                + "MATCH (c:Company {symbol: $symbol}) "
                                + "MERGE (n)-[:ABOUT]->(c)",
                        Map.of(
                                "docId", docId,
                                "title", title == null ? "" : title,
                                "source", source == null ? "" : source,
                                "url", url == null ? "" : url,
                                "publishedAt", publishedAt == null ? Instant.EPOCH.toString() : publishedAt.toString(),
                                "symbol", symbol));
                return null;
            });
        } catch (Exception ex) {
            log.warn("Graph sync failed for news article docId={}", docId, ex);
        }
    }

    public void upsertResearchNote(ResearchNote note) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run(
                        "MERGE (r:ResearchNote {id: $id}) "
                                + "SET r.ownerId = $ownerId, r.title = $title, r.createdAt = $createdAt "
                                + "WITH r "
                                + "MATCH (c:Company {symbol: $symbol}) "
                                + "MERGE (r)-[:MENTIONS]->(c)",
                        Map.of(
                                "id", note.getId().toString(),
                                "ownerId", note.getUser().getId().toString(),
                                "title", note.getTitle() == null ? "" : note.getTitle(),
                                "createdAt",
                                        note.getCreatedAt() == null
                                                ? Instant.now().toString()
                                                : note.getCreatedAt().toString(),
                                "symbol", note.getCompany().getSymbol()));
                return null;
            });
        } catch (Exception ex) {
            log.warn("Graph sync failed for research note id={}", note.getId(), ex);
        }
    }

    public void deleteResearchNote(UUID id) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (r:ResearchNote {id: $id}) DETACH DELETE r", Map.of("id", id.toString()));
                return null;
            });
        } catch (Exception ex) {
            log.warn("Graph sync failed deleting research note id={}", id, ex);
        }
    }
}

package com.quantedge.backend.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.ResearchNote;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.graph.GraphQueryService.RelatedCompany;
import com.quantedge.backend.graph.config.GraphSchemaInitializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Real Neo4j (Testcontainers), no Spring context - {@link GraphSyncService}/{@link GraphQueryService}
 * are plain classes over a {@link Driver}, so this is lighter than a {@code @SpringBootTest} and
 * needs no Postgres/Kafka/Qdrant. Covers sync idempotency, owner scoping on {@code ResearchNote},
 * and the read side's output/clamping - the properties the task asked this IT to prove.
 */
@Testcontainers
class GraphSyncAndQueryIT {

    private static final Neo4jContainer<?> NEO4J =
            new Neo4jContainer<>("neo4j:5.26-community").withAdminPassword("integration-test-password");

    private static Driver driver;
    private static GraphSyncService graphSyncService;
    private static GraphQueryService graphQueryService;

    @BeforeAll
    static void startContainerAndWireServices() {
        NEO4J.start();
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        new GraphSchemaInitializer(driver).initialize();
        graphSyncService = new GraphSyncService(driver);
        graphQueryService = new GraphQueryService(driver, 50, 3);
    }

    @AfterAll
    static void stopContainer() {
        if (driver != null) {
            driver.close();
        }
        NEO4J.stop();
    }

    private void clearGraph() {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run("MATCH (n) DETACH DELETE n");
                return null;
            });
        }
    }

    private Company company(String symbol, String name, String sector) {
        return Company.builder()
                .symbol(symbol)
                .name(name)
                .sector(sector)
                .industry("Tech")
                .exchange("NASDAQ")
                .build();
    }

    @Test
    void upsertCompanyIsIdempotent() {
        clearGraph();
        Company apple = company("AAPL", "Apple Inc.", "Technology");

        graphSyncService.upsertCompanyWithSector(apple);
        graphSyncService.upsertCompanyWithSector(apple); // second call must not create a duplicate node

        try (Session session = driver.session()) {
            long companyCount =
                    session.executeRead(tx -> tx.run("MATCH (c:Company {symbol: 'AAPL'}) RETURN count(c) AS n")
                            .single()
                            .get("n")
                            .asLong());
            long sectorCount =
                    session.executeRead(tx -> tx.run("MATCH (s:Sector {name: 'Technology'}) RETURN count(s) AS n")
                            .single()
                            .get("n")
                            .asLong());
            assertThat(companyCount).isEqualTo(1);
            assertThat(sectorCount).isEqualTo(1);
        }
    }

    @Test
    void relatedCompaniesFindsSharedSectorWithinDepthAndRespectsLimit() {
        clearGraph();
        graphSyncService.upsertCompanyWithSector(company("AAPL", "Apple Inc.", "Technology"));
        graphSyncService.upsertCompanyWithSector(company("MSFT", "Microsoft Corp.", "Technology"));
        graphSyncService.upsertCompanyWithSector(company("GOOGL", "Alphabet Inc.", "Technology"));
        graphSyncService.upsertCompanyWithSector(company("JPM", "JPMorgan Chase", "Financials"));

        List<RelatedCompany> related = graphQueryService.relatedCompanies("AAPL", 2, 50);

        assertThat(related)
                .extracting(RelatedCompany::symbol)
                .contains("MSFT", "GOOGL")
                .doesNotContain("AAPL", "JPM");

        List<RelatedCompany> limited = graphQueryService.relatedCompanies("AAPL", 2, 1);
        assertThat(limited).hasSize(1);
    }

    @Test
    void relatedCompaniesClampsAnOutOfRangeDepthWithoutErroring() {
        clearGraph();
        graphSyncService.upsertCompanyWithSector(company("AAPL", "Apple Inc.", "Technology"));
        graphSyncService.upsertCompanyWithSector(company("MSFT", "Microsoft Corp.", "Technology"));

        // maxDepth is 3 for this test's GraphQueryService instance - requesting 999 must not be
        // interpolated literally into the Cypher text, and must not error.
        List<RelatedCompany> related = graphQueryService.relatedCompanies("AAPL", 999, 10);

        assertThat(related).extracting(RelatedCompany::symbol).contains("MSFT");
    }

    @Test
    void researchNoteCarriesOwnerIdForScoping() {
        clearGraph();
        Company apple = company("AAPL", "Apple Inc.", "Technology");
        graphSyncService.upsertCompanyWithSector(apple);

        User owner = User.builder().id(UUID.randomUUID()).build();
        ResearchNote note = ResearchNote.builder()
                .id(UUID.randomUUID())
                .user(owner)
                .company(apple)
                .title("Q3 outlook")
                .content("...")
                .generatedBy("AGENT")
                .createdAt(Instant.now())
                .build();

        graphSyncService.upsertResearchNote(note);

        try (Session session = driver.session()) {
            String ownerId = session.executeRead(tx -> tx.run(
                            "MATCH (r:ResearchNote {id: $id}) RETURN r.ownerId AS ownerId",
                            java.util.Map.of("id", note.getId().toString()))
                    .single()
                    .get("ownerId")
                    .asString());
            assertThat(ownerId).isEqualTo(owner.getId().toString());
        }
    }

    @Test
    void deleteResearchNoteRemovesItAndItsRelationship() {
        clearGraph();
        Company apple = company("AAPL", "Apple Inc.", "Technology");
        graphSyncService.upsertCompanyWithSector(apple);
        User owner = User.builder().id(UUID.randomUUID()).build();
        ResearchNote note = ResearchNote.builder()
                .id(UUID.randomUUID())
                .user(owner)
                .company(apple)
                .title("Draft")
                .content("...")
                .generatedBy("USER")
                .createdAt(Instant.now())
                .build();
        graphSyncService.upsertResearchNote(note);

        graphSyncService.deleteResearchNote(note.getId());

        try (Session session = driver.session()) {
            long remaining = session.executeRead(tx -> tx.run(
                            "MATCH (r:ResearchNote {id: $id}) RETURN count(r) AS n",
                            java.util.Map.of("id", note.getId().toString()))
                    .single()
                    .get("n")
                    .asLong());
            assertThat(remaining).isZero();
        }
    }

    @Test
    void companyNewsGraphReturnsArticlesAboutTheCompanyOnly() {
        clearGraph();
        graphSyncService.upsertCompanyWithSector(company("AAPL", "Apple Inc.", "Technology"));
        graphSyncService.upsertCompanyWithSector(company("MSFT", "Microsoft Corp.", "Technology"));
        graphSyncService.upsertNewsArticle("AAPL:1", "AAPL", "Apple news", "Reuters", "https://x", Instant.now());
        graphSyncService.upsertNewsArticle("MSFT:1", "MSFT", "Microsoft news", "Reuters", "https://y", Instant.now());

        List<GraphQueryService.NewsGraphEntry> appleNews = graphQueryService.companyNewsGraph("AAPL", 10);

        assertThat(appleNews)
                .extracting(GraphQueryService.NewsGraphEntry::docId)
                .containsExactly("AAPL:1");
    }
}

package com.quantedge.backend.graph;

import java.util.List;
import java.util.Map;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.Value;

/**
 * Read side of the knowledge graph. Every query is parameterized Cypher, and both {@code limit}
 * and {@code depth} are clamped server-side before use - a caller can request less, never more,
 * than {@code quantedge.graph.query.max-limit}/{@code max-depth}, regardless of what a GraphQL
 * client passes.
 *
 * <p>Neo4j's Cypher grammar does not accept a query parameter for a variable-length path's range
 * ({@code [*1..$n]} is a syntax error - the bounds must be literal integers), so {@code depth} is
 * clamped to a plain {@code int} and interpolated into the query text via {@link String#format}.
 * This is safe (not a parameterization gap): it is a validated, clamped integer, never a string
 * built from caller input.
 */
public class GraphQueryService {

    private final Driver driver;
    private final int maxLimit;
    private final int maxDepth;

    public GraphQueryService(Driver driver, int maxLimit, int maxDepth) {
        this.driver = driver;
        this.maxLimit = maxLimit;
        this.maxDepth = maxDepth;
    }

    public record RelatedCompany(String symbol, String name, int hops) {}

    public record NewsGraphEntry(String docId, String title, String source, String url, String publishedAt) {}

    public List<RelatedCompany> relatedCompanies(String symbol, int depth, int limit) {
        int clampedDepth = clamp(depth, 1, maxDepth);
        int clampedLimit = clamp(limit, 1, maxLimit);
        String cypher = String.format(
                "MATCH (c:Company {symbol: $symbol}) "
                        + "MATCH p = (c)-[*1..%d]-(related:Company) "
                        + "WHERE related.symbol <> $symbol "
                        + "RETURN DISTINCT related.symbol AS symbol, related.name AS name, "
                        + "       min(length(p)) AS hops "
                        + "ORDER BY hops ASC, symbol ASC "
                        + "LIMIT $limit",
                clampedDepth);

        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(cypher, Map.of("symbol", symbol, "limit", clampedLimit))
                    .list(record -> new RelatedCompany(
                            record.get("symbol").asString(),
                            record.get("name").asString(),
                            record.get("hops").asInt())));
        }
    }

    public List<NewsGraphEntry> companyNewsGraph(String symbol, int limit) {
        int clampedLimit = clamp(limit, 1, maxLimit);
        String cypher = "MATCH (n:NewsArticle)-[:ABOUT]->(c:Company {symbol: $symbol}) "
                + "RETURN n.docId AS docId, n.title AS title, n.source AS source, n.url AS url, "
                + "       n.publishedAt AS publishedAt "
                + "ORDER BY n.publishedAt DESC "
                + "LIMIT $limit";

        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(cypher, Map.of("symbol", symbol, "limit", clampedLimit))
                    .list(record -> new NewsGraphEntry(
                            record.get("docId").asString(),
                            record.get("title").asString(),
                            nullableString(record.get("source")),
                            nullableString(record.get("url")),
                            nullableString(record.get("publishedAt")))));
        }
    }

    private String nullableString(Value value) {
        return value.isNull() ? null : value.asString();
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

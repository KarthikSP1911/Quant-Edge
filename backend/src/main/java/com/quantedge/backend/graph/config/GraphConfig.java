package com.quantedge.backend.graph.config;

import com.quantedge.backend.graph.GraphQueryService;
import com.quantedge.backend.graph.GraphSyncService;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the Neo4j knowledge graph, entirely behind {@code neo4j.enabled}. Every bean here is
 * individually {@code @ConditionalOnProperty} - not just this class - so that injecting
 * {@code Optional<GraphSyncService>}/{@code Optional<GraphQueryService>} elsewhere resolves to
 * empty and no Bolt connection is attempted at all when disabled, rather than a bean existing but
 * refusing to connect. Neo4j is a derived projection: nothing here ever needs to be the source of
 * truth for anything Postgres already owns.
 */
@Configuration
public class GraphConfig {

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "neo4j.enabled", havingValue = "true")
    public Driver neo4jDriver(
            @Value("${neo4j.uri}") String uri,
            @Value("${neo4j.username}") String username,
            @Value("${neo4j.password}") String password) {
        return GraphDatabase.driver(uri, AuthTokens.basic(username, password));
    }

    @Bean
    @ConditionalOnProperty(name = "neo4j.enabled", havingValue = "true")
    public GraphSchemaInitializer graphSchemaInitializer(Driver neo4jDriver) {
        return new GraphSchemaInitializer(neo4jDriver);
    }

    @Bean
    @ConditionalOnProperty(name = "neo4j.enabled", havingValue = "true")
    public GraphSyncService graphSyncService(Driver neo4jDriver, GraphSchemaInitializer graphSchemaInitializer) {
        // Depending on the initializer (even though its methods aren't called here) ensures
        // constraints/indexes run before any sync write, without every sync call site needing to
        // know that ordering matters.
        return new GraphSyncService(neo4jDriver);
    }

    @Bean
    @ConditionalOnProperty(name = "neo4j.enabled", havingValue = "true")
    public GraphQueryService graphQueryService(
            Driver neo4jDriver,
            @Value("${quantedge.graph.query.max-limit:50}") int maxLimit,
            @Value("${quantedge.graph.query.max-depth:3}") int maxDepth) {
        return new GraphQueryService(neo4jDriver, maxLimit, maxDepth);
    }
}

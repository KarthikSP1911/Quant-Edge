package com.quantedge.backend.resolver;

import java.util.List;
import java.util.Optional;

import com.quantedge.backend.graph.GraphQueryService;
import com.quantedge.backend.graph.GraphQueryService.NewsGraphEntry;
import com.quantedge.backend.graph.GraphQueryService.RelatedCompany;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

/**
 * Always registered (unlike {@link GraphQueryService}, which only exists as a bean when
 * {@code neo4j.enabled=true}) so the GraphQL schema stays resolvable either way - disabled means
 * these fields return an empty list, never a schema error, per "no existing flow depends on
 * Neo4j being up."
 */
@Controller
public class GraphResolver {

    private final Optional<GraphQueryService> graphQueryService;

    public GraphResolver(Optional<GraphQueryService> graphQueryService) {
        this.graphQueryService = graphQueryService;
    }

    @QueryMapping
    public List<RelatedCompany> relatedCompanies(
            @Argument String symbol, @Argument Integer depth, @Argument Integer limit) {
        return graphQueryService
                .map(service -> service.relatedCompanies(symbol, depth == null ? 2 : depth, limit == null ? 10 : limit))
                .orElseGet(List::of);
    }

    @QueryMapping
    public List<NewsGraphEntry> companyNewsGraph(@Argument String symbol, @Argument Integer limit) {
        return graphQueryService
                .map(service -> service.companyNewsGraph(symbol, limit == null ? 10 : limit))
                .orElseGet(List::of);
    }
}

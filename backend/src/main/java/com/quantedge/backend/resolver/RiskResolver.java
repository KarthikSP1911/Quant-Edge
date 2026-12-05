package com.quantedge.backend.resolver;

import java.util.List;

import com.quantedge.backend.dto.response.ModelCardResponse;
import com.quantedge.backend.dto.response.PortfolioRiskResponse;
import com.quantedge.backend.dto.response.RiskForecastResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.RiskQueryService;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;

/**
 * GraphQL reads for the ML risk forecaster. Always registered: with {@code ML_ENABLED=false} the
 * fields resolve to null / empty lists, never a schema error.
 */
@Controller
public class RiskResolver {

    private final RiskQueryService riskQueryService;

    public RiskResolver(RiskQueryService riskQueryService) {
        this.riskQueryService = riskQueryService;
    }

    @QueryMapping
    public RiskForecastResponse riskForecast(@Argument String symbol) {
        return riskQueryService.latest(symbol.toUpperCase()).orElse(null);
    }

    @QueryMapping
    public List<RiskForecastResponse> riskForecastHistory(@Argument String symbol, @Argument Integer days) {
        return riskQueryService.history(symbol.toUpperCase(), days == null ? 90 : days);
    }

    @QueryMapping
    public List<RiskForecastResponse> riskRanking() {
        return riskQueryService.ranking();
    }

    @QueryMapping
    public PortfolioRiskResponse portfolioRisk(@AuthenticationPrincipal User user) {
        return riskQueryService.portfolioRisk(user);
    }

    @QueryMapping
    public ModelCardResponse modelCard() {
        return riskQueryService.modelCard().orElse(null);
    }
}

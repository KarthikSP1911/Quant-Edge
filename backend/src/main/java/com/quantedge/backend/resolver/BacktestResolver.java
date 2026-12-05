package com.quantedge.backend.resolver;

import java.util.List;
import java.util.UUID;

import com.quantedge.backend.dto.response.BacktestRunResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.BacktestService;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;

/** GraphQL reads of the signed-in user's saved backtests. Works with ML off (history stays readable). */
@Controller
public class BacktestResolver {

    private final BacktestService backtestService;

    public BacktestResolver(BacktestService backtestService) {
        this.backtestService = backtestService;
    }

    @QueryMapping
    public List<BacktestRunResponse> backtestRuns(@AuthenticationPrincipal User user, @Argument Integer limit) {
        return backtestService.list(user, limit == null ? 20 : limit);
    }

    @QueryMapping
    public BacktestRunResponse backtestRun(@AuthenticationPrincipal User user, @Argument String id) {
        UUID runId;
        try {
            runId = UUID.fromString(id);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return backtestService.get(user, runId).orElse(null);
    }
}

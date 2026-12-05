package com.quantedge.backend.controller;

import com.quantedge.backend.dto.request.BacktestRequest;
import com.quantedge.backend.dto.response.BacktestRunResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.BacktestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs and saves a strategy backtest (a write: it creates a {@code backtest_runs} row). Reading the
 * history is GraphQL ({@code backtestRuns}, {@code backtestRun}). 503 when ML is disabled.
 */
@RestController
@RequestMapping("/api/v1/backtests")
@RequiredArgsConstructor
public class BacktestController {

    private final BacktestService backtestService;

    @PostMapping
    public BacktestRunResponse run(@AuthenticationPrincipal User user, @Valid @RequestBody BacktestRequest request) {
        return backtestService.run(user, request);
    }
}

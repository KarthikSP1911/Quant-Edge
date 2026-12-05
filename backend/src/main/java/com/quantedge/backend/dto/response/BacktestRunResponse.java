package com.quantedge.backend.dto.response;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A saved backtest: what was asked for plus the ML service's result. Returned by
 * {@code POST /api/v1/backtests} and the {@code backtestRun(s)} GraphQL queries. Returns and
 * drawdowns are fractions (0.12 = 12%); nullable metrics are null when undefined (e.g. Sharpe on a
 * flat equity curve, win rate with no closed trades).
 */
public record BacktestRunResponse(
        String id,
        String symbol,
        Strategy strategy,
        String requestedStartDate,
        String requestedEndDate,
        double initialCapital,
        double commissionBps,
        double slippageBps,
        String createdAt,
        Result result) {

    /** The strategy flattened for GraphQL; fields that don't apply to {@code type} are null. */
    public record Strategy(
            String type,
            Integer fast,
            Integer slow,
            Integer period,
            Double buyBelow,
            Double sellAbove,
            Integer lookback,
            Integer exitLookback) {}

    /** The ML service's response, as stored in {@code backtest_runs.result_json}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
            String startDate,
            String endDate,
            Metrics metrics,
            Metrics benchmarkMetrics,
            Double beta,
            Double alpha,
            List<Point> equityCurve,
            List<Point> benchmarkCurve,
            List<Point> drawdownCurve,
            List<Trade> trades) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metrics(
            Double totalReturn,
            Double cagr,
            Double annualVol,
            Double sharpe,
            Double sortino,
            Double maxDrawdown,
            Integer maxDrawdownDays,
            Double calmar,
            Integer trades,
            Double winRate,
            Double avgTradeReturn,
            Double exposure,
            Double finalEquity) {}

    public record Point(String date, double value) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Trade(String entryDate, double entryPrice, String exitDate, Double exitPrice, Double returnPct) {}
}

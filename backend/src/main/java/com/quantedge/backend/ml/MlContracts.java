package com.quantedge.backend.ml;

import java.util.List;

import com.quantedge.backend.dto.request.StrategySpec;

/**
 * Wire format of the ML service's {@code POST /v1/volatility/predict} and {@code POST
 * /v1/backtest/run} (see {@code ml/app/main.py}).
 * Volatilities are annualized fractions.
 */
public final class MlContracts {

    private MlContracts() {}

    /** One daily OHLCV bar, oldest first in every list. */
    public record Bar(String date, double open, double high, double low, double close, double volume) {}

    public record Series(String symbol, List<Bar> bars) {}

    public record PredictRequest(List<Bar> market, List<Series> series) {}

    public record Driver(String feature, String label, double impact) {}

    public record Forecast(
            String symbol,
            String asOf,
            int horizonDays,
            double predictedVol,
            double recentVol,
            double typicalVol,
            String regime,
            double probLow,
            double probNormal,
            double probHigh,
            double regimeLo,
            double regimeHi,
            List<Driver> drivers,
            String modelVersion) {}

    public record PredictResponse(List<Forecast> forecasts, List<String> skipped) {}

    /**
     * {@code POST /v1/backtest/run}. {@code bars} may start before {@code startDate}: the extra
     * bars only warm up indicators. {@code strategy} serializes with its {@code type} field.
     */
    public record BacktestRequest(
            StrategySpec strategy,
            List<Bar> bars,
            List<Bar> benchmark,
            String startDate,
            double initialCapital,
            double commissionBps,
            double slippageBps) {}
}

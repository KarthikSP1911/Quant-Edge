package com.quantedge.backend.dto.response;

import java.util.List;

/**
 * Portfolio-level risk built from per-stock forecasts. {@code predictedVol} and
 * {@code valueAtRisk95} cover only positions that have a forecast ({@code coveredValue}).
 * {@code correlationSource} is MEASURED (trailing return correlations from the last risk run),
 * ASSUMED_FULL (no snapshot, so every pair is taken as perfectly correlated: a conservative upper
 * bound), or NONE (nothing to compute).
 */
public record PortfolioRiskResponse(
        String asOf,
        double totalValue,
        double coveredValue,
        Double predictedVol,
        Double valueAtRisk95,
        String correlationSource,
        List<HoldingRisk> holdings,
        List<String> newlyHighRisk) {

    /** One position, ranked by forecast volatility (highest first). */
    public record HoldingRisk(
            String symbol,
            String name,
            int quantity,
            double marketValue,
            double weight,
            RiskForecastResponse forecast) {}
}

package com.quantedge.backend.dto.response;

import java.util.List;

import com.quantedge.backend.enums.RiskRegime;

/** A stored 5-day volatility forecast. Volatilities are annualized fractions (0.25 = 25%). */
public record RiskForecastResponse(
        String symbol,
        String companyName,
        String asOf,
        int horizonDays,
        double predictedVol,
        double recentVol,
        double typicalVol,
        RiskRegime regime,
        RiskRegime previousRegime,
        double probLow,
        double probNormal,
        double probHigh,
        List<Driver> drivers,
        Double realizedVol,
        String modelVersion) {

    /** One TreeSHAP contribution to the log-volatility forecast; positive pushes risk up. */
    public record Driver(String feature, String label, double impact) {}
}

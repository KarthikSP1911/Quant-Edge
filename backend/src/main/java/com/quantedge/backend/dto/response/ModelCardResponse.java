package com.quantedge.backend.dto.response;

import java.util.List;

/**
 * The volatility model's evaluation: offline walk-forward metrics from training (served by the ML
 * service) plus live tracking of stored forecasts against what then actually happened.
 */
public record ModelCardResponse(
        String version,
        String trainedAt,
        int horizonDays,
        int trainRows,
        List<String> symbols,
        String dataStart,
        String dataEnd,
        int testYearStart,
        int testYearEnd,
        int oosRows,
        List<ModelMetric> overall,
        List<YearMetric> byYear,
        RegimeEvaluation regime,
        double baselineRegimeF1Macro,
        List<FeatureImportance> featureImportance,
        List<ScatterPoint> scatter,
        double shuffledTargetR2,
        LiveTracking live) {

    public record ModelMetric(String model, String label, double rmse, double mae, double r2, double qlike) {}

    public record YearMetric(int year, double lgbmRmse, double harRmse, double ewmaRmse, double naiveRmse) {}

    public record RegimeClass(String label, double precision, double recall, double f1, int support) {}

    public record RegimeEvaluation(
            double accuracy, double f1Macro, List<RegimeClass> classes, List<List<Integer>> confusion) {}

    public record FeatureImportance(String feature, String label, double share) {}

    public record ScatterPoint(double predicted, double realized) {}

    /** Stored forecasts whose 5 days have passed: error on log volatility and regime hit rate. */
    public record LiveTracking(int evaluated, Double rmse, Double regimeAccuracy) {}
}

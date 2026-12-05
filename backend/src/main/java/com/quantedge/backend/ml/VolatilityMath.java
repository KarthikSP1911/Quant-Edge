package com.quantedge.backend.ml;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.quantedge.backend.ml.MlContracts.Bar;

/**
 * The small amount of volatility arithmetic the backend does itself: backfilling what actually
 * happened after a forecast, the correlation matrix, and portfolio volatility. It uses the same
 * definition as the ML service's target: annualized root-mean-square daily log return.
 */
public final class VolatilityMath {

    public static final int TRADING_DAYS = 252;
    /** One-sided 95% normal quantile, for 1-day parametric Value-at-Risk. */
    public static final double Z_95 = 1.6448536269514722;

    private VolatilityMath() {}

    /**
     * Realized volatility over the {@code horizon} trading days after {@code asOf}, or null when
     * {@code asOf} is not a bar date or those days have not all happened yet.
     */
    public static Double realizedVolAfter(List<Bar> barsAsc, LocalDate asOf, int horizon) {
        String day = asOf.toString();
        int idx = -1;
        for (int i = 0; i < barsAsc.size(); i++) {
            if (barsAsc.get(i).date().equals(day)) {
                idx = i;
                break;
            }
        }
        if (idx < 0 || idx + horizon >= barsAsc.size()) {
            return null;
        }
        double sumSq = 0;
        for (int i = idx + 1; i <= idx + horizon; i++) {
            double r = Math.log(barsAsc.get(i).close() / barsAsc.get(i - 1).close());
            sumSq += r * r;
        }
        return Math.sqrt(TRADING_DAYS * sumSq / horizon);
    }

    /**
     * Pearson correlation of daily log returns over the last {@code window} dates that every
     * series has. Returns null if fewer than {@code window} common returns exist.
     */
    public static double[][] correlation(List<String> symbols, Map<String, List<Bar>> barsBySymbol, int window) {
        Set<String> common = null;
        for (String s : symbols) {
            Set<String> dates = new TreeSet<>();
            barsBySymbol.get(s).forEach(b -> dates.add(b.date()));
            if (common == null) {
                common = dates;
            } else {
                common.retainAll(dates);
            }
        }
        if (common == null || common.size() < window + 1) {
            return null;
        }
        List<String> dates = new ArrayList<>(common).subList(common.size() - window - 1, common.size());
        int n = symbols.size();
        double[][] returns = new double[n][window];
        for (int k = 0; k < n; k++) {
            Map<String, Double> close = new HashMap<>();
            barsBySymbol.get(symbols.get(k)).forEach(b -> close.put(b.date(), b.close()));
            for (int t = 0; t < window; t++) {
                returns[k][t] = Math.log(close.get(dates.get(t + 1)) / close.get(dates.get(t)));
            }
        }
        double[][] corr = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i; j < n; j++) {
                double c = i == j ? 1.0 : pearson(returns[i], returns[j]);
                corr[i][j] = c;
                corr[j][i] = c;
            }
        }
        return corr;
    }

    /** Annualized dollar volatility sqrt(w' D C D w) of positions worth {@code dollars}. */
    public static double portfolioDollarVol(double[] dollars, double[] vols, double[][] corr) {
        double var = 0;
        for (int i = 0; i < dollars.length; i++) {
            for (int j = 0; j < dollars.length; j++) {
                var += dollars[i] * vols[i] * dollars[j] * vols[j] * corr[i][j];
            }
        }
        return Math.sqrt(Math.max(var, 0));
    }

    /** One-day 95% parametric Value-at-Risk in dollars from an annualized dollar volatility. */
    public static double oneDayVar95(double annualDollarVol) {
        return Z_95 * annualDollarVol / Math.sqrt(TRADING_DAYS);
    }

    private static double pearson(double[] a, double[] b) {
        double ma = mean(a);
        double mb = mean(b);
        double cov = 0;
        double va = 0;
        double vb = 0;
        for (int i = 0; i < a.length; i++) {
            cov += (a[i] - ma) * (b[i] - mb);
            va += (a[i] - ma) * (a[i] - ma);
            vb += (b[i] - mb) * (b[i] - mb);
        }
        return va == 0 || vb == 0 ? 0 : cov / Math.sqrt(va * vb);
    }

    private static double mean(double[] x) {
        double s = 0;
        for (double v : x) {
            s += v;
        }
        return s / x.length;
    }
}

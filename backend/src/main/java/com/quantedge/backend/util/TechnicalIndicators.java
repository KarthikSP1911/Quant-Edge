package com.quantedge.backend.util;

import java.math.BigDecimal;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Pure technical-indicator math. Kept numerically identical to the frontend's
 * {@code frontend/src/lib/utils/indicators.ts}, so an RSI alert fires on the same value the
 * stock page's RSI panel shows.
 */
public final class TechnicalIndicators {

    private TechnicalIndicators() {}

    /**
     * Latest Wilder-smoothed RSI over {@code closes} (oldest first). Averages are seeded with the
     * simple mean of the first {@code period} changes, then smoothed over every later change, the
     * same as {@code computeRsi}. Empty when there are fewer than {@code period + 2} closes (the
     * frontend shows no RSI point either). A window with no losses reads 100.
     */
    public static OptionalDouble rsi(List<BigDecimal> closes, int period) {
        if (period < 1 || closes.size() < period + 2) {
            return OptionalDouble.empty();
        }
        double avgGain = 0;
        double avgLoss = 0;
        for (int i = 1; i <= period; i++) {
            double change = change(closes, i);
            avgGain += Math.max(change, 0);
            avgLoss += Math.max(-change, 0);
        }
        avgGain /= period;
        avgLoss /= period;

        for (int i = period + 1; i < closes.size(); i++) {
            double change = change(closes, i);
            avgGain = (avgGain * (period - 1) + Math.max(change, 0)) / period;
            avgLoss = (avgLoss * (period - 1) + Math.max(-change, 0)) / period;
        }
        if (avgLoss == 0) {
            return OptionalDouble.of(100);
        }
        return OptionalDouble.of(100 - 100 / (1 + avgGain / avgLoss));
    }

    private static double change(List<BigDecimal> closes, int i) {
        return closes.get(i).doubleValue() - closes.get(i - 1).doubleValue();
    }
}

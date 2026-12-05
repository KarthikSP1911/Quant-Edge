package com.quantedge.backend.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.DoubleStream;

import org.junit.jupiter.api.Test;

class TechnicalIndicatorsTest {

    private static List<BigDecimal> closes(double... values) {
        return DoubleStream.of(values).mapToObj(BigDecimal::valueOf).toList();
    }

    @Test
    void matchesTheFrontendComputeRsiOnWildersSeries() {
        // Wilder's textbook closes. Expected value produced by running the algorithm in
        // frontend/src/lib/utils/indicators.ts#computeRsi on the same input.
        List<BigDecimal> series = closes(
                44.34, 44.09, 44.15, 43.61, 44.33, 44.83, 45.10, 45.42, 45.84, 46.08, 45.89, 46.03, 45.61, 46.28, 46.28,
                46.00, 46.03, 46.41, 46.22, 45.64, 46.21, 46.25, 45.71, 46.45, 45.78, 45.35, 44.03, 44.18, 44.22, 44.57,
                43.42, 42.66, 43.13);

        assertThat(TechnicalIndicators.rsi(series, 14).getAsDouble()).isCloseTo(37.788771982057824, within(1e-9));
    }

    @Test
    void allGainsReadsOneHundred() {
        double[] up = DoubleStream.iterate(100, v -> v + 1).limit(30).toArray();
        assertThat(TechnicalIndicators.rsi(closes(up), 14).getAsDouble()).isEqualTo(100.0);
    }

    @Test
    void allLossesReadsZero() {
        double[] down = DoubleStream.iterate(100, v -> v - 1).limit(30).toArray();
        assertThat(TechnicalIndicators.rsi(closes(down), 14).getAsDouble()).isEqualTo(0.0);
    }

    @Test
    void tooFewClosesIsEmpty() {
        double[] fifteen = DoubleStream.iterate(100, v -> v + 1).limit(15).toArray();
        assertThat(TechnicalIndicators.rsi(closes(fifteen), 14)).isEmpty();
        double[] sixteen = DoubleStream.iterate(100, v -> v + 1).limit(16).toArray();
        assertThat(TechnicalIndicators.rsi(closes(sixteen), 14)).isPresent();
    }
}

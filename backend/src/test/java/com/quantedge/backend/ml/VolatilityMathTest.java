package com.quantedge.backend.ml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.quantedge.backend.ml.MlContracts.Bar;
import org.junit.jupiter.api.Test;

class VolatilityMathTest {

    private static List<Bar> bars(double... closes) {
        List<Bar> out = new ArrayList<>();
        LocalDate d = LocalDate.of(2026, 1, 1);
        for (double c : closes) {
            out.add(new Bar(d.toString(), c, c, c, c, 1000));
            d = d.plusDays(1);
        }
        return out;
    }

    @Test
    void realizedVolAfterUsesOnlyTheHorizonDaysAfterAsOf() {
        // Returns after day 0: +10%, -10%, ... (log). Day 0's own move must not count.
        double up = Math.exp(0.1);
        List<Bar> b = bars(100, 100 * up, 100, 100 * up, 100, 100 * up, 999);
        Double vol = VolatilityMath.realizedVolAfter(b, LocalDate.of(2026, 1, 1), 5);
        assertThat(vol).isCloseTo(Math.sqrt(252 * 0.01), within(1e-9));
    }

    @Test
    void realizedVolAfterIsNullUntilTheHorizonHasPassed() {
        List<Bar> b = bars(100, 101, 102, 103, 104);
        assertThat(VolatilityMath.realizedVolAfter(b, LocalDate.of(2026, 1, 1), 5))
                .isNull();
        assertThat(VolatilityMath.realizedVolAfter(b, LocalDate.of(2025, 1, 1), 1))
                .isNull();
    }

    @Test
    void correlationOfMirroredSeriesIsMinusOne() {
        List<Bar> a = bars(100, 110, 99, 120, 115, 130);
        List<Bar> mirrored = new ArrayList<>();
        for (Bar x : a) {
            mirrored.add(new Bar(x.date(), 0, 0, 0, 10000 / x.close(), 0));
        }
        double[][] c = VolatilityMath.correlation(List.of("A", "B"), Map.of("A", a, "B", mirrored), 5);
        assertThat(c[0][0]).isEqualTo(1.0);
        assertThat(c[0][1]).isCloseTo(-1.0, within(1e-9));
        assertThat(c[1][0]).isEqualTo(c[0][1]);
    }

    @Test
    void correlationNeedsEnoughCommonHistory() {
        List<Bar> a = bars(100, 101, 102);
        assertThat(VolatilityMath.correlation(List.of("A"), Map.of("A", a), 5)).isNull();
    }

    @Test
    void portfolioVolDiversifiesWithCorrelation() {
        double[] dollars = {1000, 1000};
        double[] vols = {0.2, 0.2};
        double full = VolatilityMath.portfolioDollarVol(dollars, vols, new double[][] {{1, 1}, {1, 1}});
        double none = VolatilityMath.portfolioDollarVol(dollars, vols, new double[][] {{1, 0}, {0, 1}});
        assertThat(full).isCloseTo(400, within(1e-9));
        assertThat(none).isCloseTo(400 / Math.sqrt(2), within(1e-9));
        assertThat(VolatilityMath.oneDayVar95(full)).isCloseTo(1.6448536 * 400 / Math.sqrt(252), within(1e-6));
    }
}

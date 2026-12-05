package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import com.quantedge.backend.cache.PriceCache;
import com.quantedge.backend.cache.RsiStateCache;
import com.quantedge.backend.external.dto.FinnhubQuoteResponse;
import com.quantedge.backend.service.AlertSignals.RsiReading;
import com.quantedge.backend.util.TechnicalIndicators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AlertSignalsTest {

    private static final ZoneId NY = ZoneId.of("America/New_York");

    @Mock
    private PriceCache priceCache;

    @Mock
    private DailyBarsService dailyBarsService;

    @Mock
    private RsiStateCache rsiStateCache;

    private AlertSignals signals;

    @BeforeEach
    void setUp() {
        signals = new AlertSignals(priceCache, dailyBarsService, rsiStateCache);
    }

    private static FinnhubQuoteResponse quote(double prevClose, LocalDate tradeDate) {
        long ts = ZonedDateTime.of(tradeDate.atTime(12, 0), NY).toEpochSecond();
        return new FinnhubQuoteResponse(0, 0, 0, 0, prevClose, ts);
    }

    /** 30 alternating bars ending on {@code lastDate}. */
    private static List<DailyBar> bars(LocalDate lastDate) {
        List<DailyBar> bars = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            BigDecimal close = BigDecimal.valueOf(100 + (i % 3) - (i % 2));
            bars.add(new DailyBar(lastDate.minusDays(29 - i), close, close, close, close, 0));
        }
        return bars;
    }

    private static List<BigDecimal> closes(List<DailyBar> bars) {
        return new ArrayList<>(bars.stream().map(DailyBar::close).toList());
    }

    @Test
    void percentChangeAgainstPreviousClose() {
        when(priceCache.get("AAPL", FinnhubQuoteResponse.class))
                .thenReturn(Optional.of(quote(200, LocalDate.of(2026, 12, 1))));

        assertThat(signals.percentChange("AAPL", BigDecimal.valueOf(206)))
                .hasValueSatisfying(pct -> assertThat(pct).isEqualByComparingTo("3"));
    }

    @Test
    void percentChangeEmptyWithoutQuoteOrPreviousClose() {
        when(priceCache.get("AAPL", FinnhubQuoteResponse.class)).thenReturn(Optional.empty());
        assertThat(signals.percentChange("AAPL", BigDecimal.TEN)).isEmpty();

        when(priceCache.get("AAPL", FinnhubQuoteResponse.class))
                .thenReturn(Optional.of(quote(0, LocalDate.of(2026, 12, 1))));
        assertThat(signals.percentChange("AAPL", BigDecimal.TEN)).isEmpty();
    }

    @Test
    void rsiAppendsTheTickWhenTheTradeIsNewerThanTheLastBar() {
        LocalDate lastBar = LocalDate.of(2026, 11, 30);
        List<DailyBar> history = bars(lastBar);
        when(dailyBarsService.getDailyBars("AAPL", 300)).thenReturn(history);
        when(priceCache.get("AAPL", FinnhubQuoteResponse.class))
                .thenReturn(Optional.of(quote(100, lastBar.plusDays(1))));
        when(rsiStateCache.get("AAPL")).thenReturn(OptionalDouble.of(40));

        RsiReading reading = signals.rsi("AAPL", BigDecimal.valueOf(110));

        List<BigDecimal> expected = closes(history);
        expected.add(BigDecimal.valueOf(110));
        double want = TechnicalIndicators.rsi(expected, 14).getAsDouble();
        assertThat(reading.previous()).hasValue(40);
        assertThat(reading.current().getAsDouble()).isCloseTo(want, within(1e-9));
        verify(rsiStateCache).put(eq("AAPL"), doubleThat(v -> Math.abs(v - want) < 1e-9));
    }

    @Test
    void rsiReplacesTodaysBarWhenTheTradeIsOnThatDate() {
        LocalDate lastBar = LocalDate.of(2026, 12, 1);
        List<DailyBar> history = bars(lastBar);
        when(dailyBarsService.getDailyBars("AAPL", 300)).thenReturn(history);
        when(priceCache.get("AAPL", FinnhubQuoteResponse.class)).thenReturn(Optional.of(quote(100, lastBar)));
        when(rsiStateCache.get("AAPL")).thenReturn(OptionalDouble.empty());

        RsiReading reading = signals.rsi("AAPL", BigDecimal.valueOf(90));

        List<BigDecimal> expected = closes(history);
        expected.set(expected.size() - 1, BigDecimal.valueOf(90));
        assertThat(reading.previous()).isEmpty();
        assertThat(reading.current().getAsDouble())
                .isCloseTo(TechnicalIndicators.rsi(expected, 14).getAsDouble(), within(1e-9));
    }

    @Test
    void rsiWithoutBarsKeepsTheStoredValue() {
        when(dailyBarsService.getDailyBars("AAPL", 300)).thenReturn(List.of());
        when(rsiStateCache.get("AAPL")).thenReturn(OptionalDouble.of(55));

        RsiReading reading = signals.rsi("AAPL", BigDecimal.TEN);

        assertThat(reading.current()).isEmpty();
        verify(rsiStateCache, never()).put(anyString(), anyDouble());
    }
}

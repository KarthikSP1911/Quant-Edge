package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.quantedge.backend.cache.ChartCache;
import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.external.TwelveDataClient;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse.Candle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DailyBarsServiceTest {

    @Mock
    private ChartCache chartCache;

    @Mock
    private TwelveDataClient twelveDataClient;

    private MutableClock clock;
    private DailyBarsService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-01T15:00:00Z"));
        service = new DailyBarsService(chartCache, twelveDataClient, clock);
    }

    /** Twelve Data returns newest-first; build that shape. */
    private static TwelveDataTimeSeriesResponse series(int days) {
        List<Candle> candles = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 1, 1);
        for (int i = days - 1; i >= 0; i--) {
            String close = String.valueOf(100 + i);
            candles.add(new Candle(start.plusDays(i) + " 00:00:00", close, close, close, close, "1000"));
        }
        return new TwelveDataTimeSeriesResponse(null, candles, "ok", null);
    }

    @Test
    void cacheHitReturnsOldestFirstAndTrimsToN() {
        when(chartCache.get("AAPL", "1day", 300, TwelveDataTimeSeriesResponse.class))
                .thenReturn(Optional.of(series(10)));

        List<DailyBar> bars = service.getDailyBars("AAPL", 3);

        assertThat(bars).hasSize(3);
        assertThat(bars.get(0).date()).isEqualTo(LocalDate.of(2026, 1, 8));
        assertThat(bars.get(2).date()).isEqualTo(LocalDate.of(2026, 1, 10));
        verifyNoInteractions(twelveDataClient);
    }

    @Test
    void longRequestsUseTheHistoryBucket() {
        when(chartCache.get("AAPL", "1day-history", 5000, TwelveDataTimeSeriesResponse.class))
                .thenReturn(Optional.empty());
        when(twelveDataClient.getTimeSeries("AAPL", "1day", 5000)).thenReturn(series(5));

        List<DailyBar> bars = service.getDailyBars("AAPL", 1000);

        assertThat(bars).hasSize(5);
        verify(chartCache).put(eq("AAPL"), eq("1day-history"), eq(5000), any(), any());
    }

    @Test
    void upstreamErrorIsNotCachedAndBacksOff() {
        when(chartCache.get(anyString(), anyString(), anyInt(), eq(TwelveDataTimeSeriesResponse.class)))
                .thenReturn(Optional.empty());
        when(twelveDataClient.getTimeSeries("AAPL", "1day", 300)).thenThrow(new ExternalApiException("rate limited"));

        assertThat(service.getDailyBars("AAPL", 30)).isEmpty();
        assertThat(service.getDailyBars("AAPL", 30)).isEmpty();
        verify(twelveDataClient, times(1)).getTimeSeries("AAPL", "1day", 300);
        verify(chartCache, never()).put(anyString(), anyString(), anyInt(), any(), any());

        clock.advance(DailyBarsService.FAILURE_BACKOFF.plusSeconds(1));
        service.getDailyBars("AAPL", 30);
        verify(twelveDataClient, times(2)).getTimeSeries("AAPL", "1day", 300);
    }

    @Test
    void errorBodyWithoutValuesIsTreatedAsFailure() {
        when(chartCache.get("AAPL", "1day", 300, TwelveDataTimeSeriesResponse.class))
                .thenReturn(Optional.empty());
        when(twelveDataClient.getTimeSeries("AAPL", "1day", 300))
                .thenReturn(new TwelveDataTimeSeriesResponse(null, null, "error", "limit reached"));

        assertThat(service.getDailyBars("AAPL", 30)).isEmpty();
        verify(chartCache, never()).put(anyString(), anyString(), anyInt(), any(), any());
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(java.time.Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

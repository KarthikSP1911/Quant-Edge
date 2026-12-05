package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.quantedge.backend.cache.ChartCache;
import com.quantedge.backend.external.TwelveDataClient;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Cache-first daily candles for any caller that needs history: the time machine, RSI alerts and
 * the strategy backtester. Requests are rounded up to one of two buckets so callers share cache
 * entries instead of each spending a Twelve Data call on its own window:
 *
 * <ul>
 *   <li>up to {@value #RECENT_BARS} bars: {@code chart:{symbol}:1day:300}, the same entry the ML
 *       risk job fills, kept for an hour (CLAUDE.md: charts 15-60 min);
 *   <li>anything longer: {@code chart:{symbol}:1day-history:5000}, kept for 24 hours.
 * </ul>
 *
 * <p>Upstream errors are not cached. A symbol that failed is skipped for {@link #FAILURE_BACKOFF}
 * so a hot caller (the Kafka alert evaluator) can't burn the Twelve Data 800/day budget retrying.
 */
@Service
public class DailyBarsService {

    private static final Logger log = LoggerFactory.getLogger(DailyBarsService.class);

    static final int RECENT_BARS = 300;
    static final int HISTORY_BARS = 5000;
    private static final String RECENT_INTERVAL = "1day";
    private static final String HISTORY_INTERVAL = "1day-history";
    private static final Duration RECENT_TTL = Duration.ofMinutes(60);
    private static final Duration HISTORY_TTL = Duration.ofHours(24);
    static final Duration FAILURE_BACKOFF = Duration.ofMinutes(10);

    private final ChartCache chartCache;
    private final TwelveDataClient twelveDataClient;
    private final Clock clock;
    private final Map<String, Instant> failedUntil = new ConcurrentHashMap<>();

    @Autowired
    public DailyBarsService(ChartCache chartCache, TwelveDataClient twelveDataClient) {
        this(chartCache, twelveDataClient, Clock.systemUTC());
    }

    DailyBarsService(ChartCache chartCache, TwelveDataClient twelveDataClient, Clock clock) {
        this.chartCache = chartCache;
        this.twelveDataClient = twelveDataClient;
        this.clock = clock;
    }

    /**
     * The last {@code n} daily bars for {@code symbol}, oldest first. Returns fewer when the
     * symbol has less history, and an empty list when no data could be loaded.
     */
    public List<DailyBar> getDailyBars(String symbol, int n) {
        if (n <= 0) {
            return List.of();
        }
        boolean recent = n <= RECENT_BARS;
        String interval = recent ? RECENT_INTERVAL : HISTORY_INTERVAL;
        int bucket = recent ? RECENT_BARS : HISTORY_BARS;

        TwelveDataTimeSeriesResponse series = chartCache
                .get(symbol, interval, bucket, TwelveDataTimeSeriesResponse.class)
                .filter(cached -> cached.values() != null)
                .orElseGet(() -> fetch(symbol, interval, bucket, recent ? RECENT_TTL : HISTORY_TTL));
        if (series == null || series.values() == null) {
            return List.of();
        }

        List<DailyBar> bars = series.values().stream()
                .map(DailyBarsService::toBar)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(DailyBar::date))
                .toList();
        return bars.size() <= n ? bars : bars.subList(bars.size() - n, bars.size());
    }

    private TwelveDataTimeSeriesResponse fetch(String symbol, String interval, int bucket, Duration ttl) {
        Instant now = clock.instant();
        Instant blockedUntil = failedUntil.get(symbol);
        if (blockedUntil != null && now.isBefore(blockedUntil)) {
            return null;
        }
        try {
            TwelveDataTimeSeriesResponse fetched = twelveDataClient.getTimeSeries(symbol, "1day", bucket);
            if (fetched == null || fetched.values() == null) {
                log.warn(
                        "Twelve Data returned no daily bars for {}: {}",
                        symbol,
                        fetched == null ? "empty body" : fetched.message());
                failedUntil.put(symbol, now.plus(FAILURE_BACKOFF));
                return null;
            }
            failedUntil.remove(symbol);
            chartCache.put(symbol, interval, bucket, fetched, ttl);
            return fetched;
        } catch (RuntimeException ex) {
            log.warn("Could not load daily bars for {}: {}", symbol, ex.getMessage());
            failedUntil.put(symbol, now.plus(FAILURE_BACKOFF));
            return null;
        }
    }

    private static DailyBar toBar(TwelveDataTimeSeriesResponse.Candle c) {
        try {
            return new DailyBar(
                    LocalDate.parse(c.datetime().substring(0, 10)),
                    new BigDecimal(c.open()),
                    new BigDecimal(c.high()),
                    new BigDecimal(c.low()),
                    new BigDecimal(c.close()),
                    c.volume() == null ? 0L : new BigDecimal(c.volume()).longValue());
        } catch (RuntimeException ex) {
            return null;
        }
    }
}

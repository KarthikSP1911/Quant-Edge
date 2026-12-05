package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import com.quantedge.backend.cache.PriceCache;
import com.quantedge.backend.cache.RsiStateCache;
import com.quantedge.backend.external.dto.FinnhubQuoteResponse;
import com.quantedge.backend.util.TechnicalIndicators;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Market signals the signal-based alert types need beyond the raw tick price: the day's percent
 * move and RSI(14). Everything is read cache-first; nothing here calls Finnhub, and Twelve Data is
 * only reached through {@link DailyBarsService} on a cold cache.
 */
@Component
@RequiredArgsConstructor
public class AlertSignals {

    static final int RSI_PERIOD = 14;
    private static final int RSI_BARS = 300;
    private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");

    private final PriceCache priceCache;
    private final DailyBarsService dailyBarsService;
    private final RsiStateCache rsiStateCache;

    /**
     * Percent change of {@code price} against the previous close from the cached Finnhub quote
     * (the price sync writes it just before publishing the tick). Empty when there is no usable
     * previous close.
     */
    public Optional<BigDecimal> percentChange(String symbol, BigDecimal price) {
        return priceCache
                .get(symbol, FinnhubQuoteResponse.class)
                .map(FinnhubQuoteResponse::previousClose)
                .filter(prevClose -> prevClose > 0)
                .map(prevClose -> {
                    BigDecimal prev = BigDecimal.valueOf(prevClose);
                    return price.subtract(prev)
                            .multiply(BigDecimal.valueOf(100))
                            .divide(prev, 4, RoundingMode.HALF_UP);
                });
    }

    /**
     * RSI(14) with {@code price} as the latest close, plus the value stored on the previous
     * evaluation. Stores the new value for next time. {@code current} is empty when there isn't
     * enough history; {@code previous} is empty on the first observation.
     */
    public RsiReading rsi(String symbol, BigDecimal price) {
        OptionalDouble previous = rsiStateCache.get(symbol);
        List<DailyBar> bars = dailyBarsService.getDailyBars(symbol, RSI_BARS);
        if (bars.isEmpty()) {
            return new RsiReading(previous, OptionalDouble.empty());
        }
        OptionalDouble current = TechnicalIndicators.rsi(closesWithLivePrice(symbol, bars, price), RSI_PERIOD);
        current.ifPresent(value -> rsiStateCache.put(symbol, value));
        return new RsiReading(previous, current);
    }

    /**
     * Daily closes with the tick price folded in: it replaces the last bar's close when the last
     * trade happened on that bar's date, and is appended as a new bar when it happened later. A
     * weekend tick (last trade on Friday) leaves the bars unchanged, so RSI doesn't drift while
     * the market is shut.
     */
    private List<BigDecimal> closesWithLivePrice(String symbol, List<DailyBar> bars, BigDecimal price) {
        List<BigDecimal> closes = new ArrayList<>(bars.size() + 1);
        bars.forEach(bar -> closes.add(bar.close()));
        LocalDate lastBarDate = bars.get(bars.size() - 1).date();
        LocalDate tradeDate = priceCache
                .get(symbol, FinnhubQuoteResponse.class)
                .filter(quote -> quote.timestamp() > 0)
                .map(quote -> LocalDate.ofInstant(Instant.ofEpochSecond(quote.timestamp()), MARKET_ZONE))
                .orElse(LocalDate.now(MARKET_ZONE));
        if (tradeDate.isEqual(lastBarDate)) {
            closes.set(closes.size() - 1, price);
        } else if (tradeDate.isAfter(lastBarDate)) {
            closes.add(price);
        }
        return closes;
    }

    /** RSI before and after this tick. */
    public record RsiReading(OptionalDouble previous, OptionalDouble current) {}
}

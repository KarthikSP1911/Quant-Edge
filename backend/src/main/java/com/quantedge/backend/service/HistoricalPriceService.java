package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Resolves a single symbol's closing price on (or, for non-trading days, the most recent trading
 * day at or before) a given past date. Used by the portfolio time machine. Bars come from
 * {@link DailyBarsService}, which shares its cached history with RSI alerts and the backtester.
 */
@Service
@RequiredArgsConstructor
public class HistoricalPriceService {

    private static final int MAX_OUTPUT_SIZE = 5000;

    private final DailyBarsService dailyBarsService;

    public Optional<BigDecimal> getClosePriceAsOf(String symbol, LocalDate date) {
        List<DailyBar> bars = dailyBarsService.getDailyBars(symbol, resolveOutputSize(date));
        DailyBar match = null;
        for (DailyBar bar : bars) {
            if (bar.date().isAfter(date)) {
                break;
            }
            match = bar;
        }
        return Optional.ofNullable(match).map(DailyBar::close);
    }

    private int resolveOutputSize(LocalDate date) {
        long daysSinceDate = Duration.between(
                        date.atStartOfDay(), LocalDate.now().atStartOfDay())
                .toDays();
        return (int) Math.min(MAX_OUTPUT_SIZE, Math.max(30, daysSinceDate + 30));
    }
}

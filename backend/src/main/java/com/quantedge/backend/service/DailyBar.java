package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One daily OHLCV candle, as served by {@link DailyBarsService} (oldest-first lists). */
public record DailyBar(
        LocalDate date, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close, long volume) {}

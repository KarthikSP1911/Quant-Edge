package com.quantedge.backend.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * {@code POST /api/v1/backtests}. Costs are in basis points; capital, commission and slippage
 * default to 10,000, 0 and 5 when omitted.
 */
public record BacktestRequest(
        @NotBlank String symbol,
        @NotNull @Valid StrategySpec strategy,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @DecimalMin("100") @DecimalMax("1000000000") BigDecimal initialCapital,
        @DecimalMin("0") @DecimalMax("100") BigDecimal commissionBps,
        @DecimalMin("0") @DecimalMax("100") BigDecimal slippageBps) {}

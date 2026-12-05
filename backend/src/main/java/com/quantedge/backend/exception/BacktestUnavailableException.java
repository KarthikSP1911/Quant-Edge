package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

/** Backtests run in the ML service, which is switched off. */
public class BacktestUnavailableException extends ApiException {

    public BacktestUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "Backtesting needs the ML service (ML_ENABLED=false).");
    }
}

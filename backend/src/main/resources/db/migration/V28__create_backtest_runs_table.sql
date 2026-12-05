-- One saved strategy backtest per row (Strategy Backtester; running one needs ML_ENABLED). The
-- full result - metrics, equity/benchmark/drawdown curves and trades - is stored as JSONB so the
-- history can be reopened without re-running it. BacktestService keeps the newest 50 per user.
CREATE TABLE backtest_runs (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    symbol VARCHAR(10) NOT NULL,
    strategy_type VARCHAR(20) NOT NULL,
    -- The strategy spec as submitted, e.g. {"type":"SMA_CROSS","fast":20,"slow":50}.
    strategy_json JSONB NOT NULL,
    -- Requested window and costs: startDate, endDate, initialCapital, commissionBps, slippageBps.
    params_json JSONB NOT NULL,
    -- The ML service's response, verbatim.
    result_json JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_backtest_runs_user_created ON backtest_runs(user_id, created_at DESC);

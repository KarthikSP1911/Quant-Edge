-- One row per company per trading day per model version: the ML service's 5-day volatility
-- forecast (feature flag ML_ENABLED). realized_vol is backfilled once the 5 trading days have
-- happened, which is what the live model-tracking numbers are computed from.
CREATE TABLE risk_forecasts (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    as_of DATE NOT NULL,
    horizon_days SMALLINT NOT NULL,
    predicted_vol DOUBLE PRECISION NOT NULL,
    recent_vol DOUBLE PRECISION NOT NULL,
    typical_vol DOUBLE PRECISION NOT NULL,
    regime VARCHAR(10) NOT NULL,
    previous_regime VARCHAR(10),
    prob_low DOUBLE PRECISION NOT NULL,
    prob_normal DOUBLE PRECISION NOT NULL,
    prob_high DOUBLE PRECISION NOT NULL,
    regime_lo DOUBLE PRECISION NOT NULL,
    regime_hi DOUBLE PRECISION NOT NULL,
    drivers JSONB NOT NULL,
    model_version VARCHAR(40) NOT NULL,
    realized_vol DOUBLE PRECISION,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_risk_forecasts_company_day_model UNIQUE (company_id, as_of, model_version)
);

-- Stock page and ranking read the latest row per company.
CREATE INDEX idx_risk_forecasts_company_as_of ON risk_forecasts(company_id, as_of DESC);

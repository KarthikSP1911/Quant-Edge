"""QuantEdge ML service: serves the 5-day volatility forecaster.

Stateless: the Spring backend sends recent daily bars (it owns every market-data call, the cache
and the rate limits) and gets back forecasts. This service never calls an external API.
Every /v1 endpoint requires the X-ML-Key header to match ML_SHARED_SECRET. If the secret is not
configured, those endpoints refuse with 503 rather than run unauthenticated.
"""

from __future__ import annotations

import hmac
import json
import math
import os
from pathlib import Path

import lightgbm as lgb
import numpy as np
import pandas as pd
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

from quantedge_ml.features import REGIME_NAMES, add_features, regime_of

ARTIFACTS = Path(os.environ.get("ML_ARTIFACTS_DIR", Path(__file__).resolve().parents[1] / "artifacts"))
MIN_BARS = 140  # rv_66 / beta_66 plus 126 days of rv_5 history for the regime cut-offs

booster = lgb.Booster(model_file=str(ARTIFACTS / "vol_lgbm.txt"))
meta = json.loads((ARTIFACTS / "meta.json").read_text())
metrics = json.loads((ARTIFACTS / "metrics.json").read_text())
FEATURES: list[str] = meta["features"]
LABELS: dict[str, str] = meta["feature_labels"]
RESID_STD: float = meta["residual_std"]

app = FastAPI(title="QuantEdge ML", version=meta["version"])


def require_key(x_ml_key: str | None = Header(default=None)) -> None:
    secret = os.environ.get("ML_SHARED_SECRET", "")
    if not secret:
        raise HTTPException(status_code=503, detail="ML_SHARED_SECRET is not configured")
    if not x_ml_key or not hmac.compare_digest(x_ml_key, secret):
        raise HTTPException(status_code=401, detail="invalid X-ML-Key")


class Bar(BaseModel):
    date: str
    open: float
    high: float
    low: float
    close: float
    volume: float


class Series(BaseModel):
    symbol: str
    bars: list[Bar]


class PredictRequest(BaseModel):
    market: list[Bar] = Field(min_length=MIN_BARS)
    series: list[Series] = Field(min_length=1, max_length=100)


class Driver(BaseModel):
    feature: str
    label: str
    impact: float  # contribution to log-volatility; > 0 pushes the forecast up


class Forecast(BaseModel):
    symbol: str
    asOf: str
    horizonDays: int
    predictedVol: float  # annualized, median forecast of the next 5 trading days
    recentVol: float  # realized over the past 22 trading days
    typicalVol: float  # this stock's median weekly vol over the past year
    regime: str
    probLow: float
    probNormal: float
    probHigh: float
    regimeLo: float  # this stock's LOW / HIGH cut-offs on asOf (annualized vol)
    regimeHi: float
    drivers: list[Driver]
    modelVersion: str


class PredictResponse(BaseModel):
    forecasts: list[Forecast]
    skipped: list[str]


def _norm_cdf(x: float) -> float:
    return 0.5 * (1.0 + math.erf(x / math.sqrt(2.0)))


def _frame(bars: list[Bar]) -> pd.DataFrame:
    return pd.DataFrame([b.model_dump() for b in bars])


def forecast_one(series: Series, market: pd.DataFrame) -> Forecast | None:
    if len(series.bars) < MIN_BARS:
        return None
    f = add_features(_frame(series.bars), market, with_target=False)
    last = f.iloc[-1]
    if last[FEATURES + ["regime_lo", "regime_hi"]].isna().any():
        return None
    row = f[FEATURES].iloc[[-1]]
    p = float(booster.predict(row)[0])
    contrib = booster.predict(row, pred_contrib=True)[0][:-1]  # last entry is the bias term
    top = sorted(zip(FEATURES, contrib), key=lambda t: -abs(t[1]))[:3]

    lo, hi = float(last["regime_lo"]), float(last["regime_hi"])
    # Regime probabilities: the forecast's log-error is ~Normal(0, residual_std) out of sample.
    p_low = _norm_cdf((math.log(lo) - p) / RESID_STD)
    p_high = 1.0 - _norm_cdf((math.log(hi) - p) / RESID_STD)
    trailing = np.log(f["rv_5"].replace(0, np.nan).dropna().tail(meta["regime_window"]))
    pred = math.exp(p)
    return Forecast(
        symbol=series.symbol,
        asOf=str(last["date"].date()),
        horizonDays=meta["horizon_days"],
        predictedVol=round(pred, 6),
        recentVol=round(float(last["rv_22"]), 6),
        typicalVol=round(float(np.exp(trailing.median())), 6),
        regime=REGIME_NAMES[int(regime_of(pred, lo, hi))],
        probLow=round(p_low, 4),
        probNormal=round(max(0.0, 1.0 - p_low - p_high), 4),
        probHigh=round(p_high, 4),
        regimeLo=round(lo, 6),
        regimeHi=round(hi, 6),
        drivers=[Driver(feature=k, label=LABELS[k], impact=round(float(v), 4)) for k, v in top],
        modelVersion=meta["version"],
    )


@app.get("/health")
def health() -> dict:
    return {"status": "UP", "modelVersion": meta["version"]}


@app.post("/v1/volatility/predict", response_model=PredictResponse, dependencies=[Depends(require_key)])
def predict(req: PredictRequest) -> PredictResponse:
    market = _frame(req.market)
    forecasts, skipped = [], []
    for s in req.series:
        result = forecast_one(s, market)
        if result is None:
            skipped.append(s.symbol)
        else:
            forecasts.append(result)
    return PredictResponse(forecasts=forecasts, skipped=skipped)


@app.get("/v1/model/card", dependencies=[Depends(require_key)])
def model_card() -> dict:
    return {"meta": meta, "metrics": metrics}

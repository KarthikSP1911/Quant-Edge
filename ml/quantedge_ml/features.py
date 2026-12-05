"""Feature engineering shared by training and serving.

Every feature on row t uses only bars dated t or earlier. The training target ``y`` is the only
column that looks forward, and it is built only when ``with_target=True``. Serving calls the same
function with ``with_target=False``, so the model sees identical features in both places.
"""

from __future__ import annotations

import numpy as np
import pandas as pd

H = 5  # forecast horizon, trading days
ANNUALIZE = 252
REGIME_WINDOW = 252  # trailing days used for a stock's own LOW/NORMAL/HIGH cut-offs
REGIME_MIN_PERIODS = 126
REGIME_QUANTILES = (0.33, 0.67)
EWMA_LAMBDA = 0.94  # RiskMetrics daily decay

FEATURES = [
    "rv_1",
    "rv_5",
    "rv_22",
    "rv_66",
    "park_22",
    "ewma_vol",
    "vol_z",
    "ret_1",
    "ret_5",
    "ret_22",
    "dd_22",
    "rv_ratio",
    "mkt_rv_5",
    "mkt_rv_22",
    "beta_66",
]

FEATURE_LABELS = {
    "rv_1": "Yesterday's move",
    "rv_5": "Past-week volatility",
    "rv_22": "Past-month volatility",
    "rv_66": "Past-quarter volatility",
    "park_22": "Intraday range (month)",
    "ewma_vol": "Recent volatility trend",
    "vol_z": "Volume spike",
    "ret_1": "1-day return",
    "ret_5": "1-week return",
    "ret_22": "1-month return",
    "dd_22": "Drawdown from 1-month high",
    "rv_ratio": "Volatility expanding",
    "mkt_rv_5": "Market volatility (week)",
    "mkt_rv_22": "Market volatility (month)",
    "beta_66": "Sensitivity to market",
}

OHLCV = ["date", "open", "high", "low", "close", "volume"]


def _prepare(bars: pd.DataFrame) -> pd.DataFrame:
    d = bars[OHLCV].copy()
    d["date"] = pd.to_datetime(d["date"]).dt.normalize()
    for c in OHLCV[1:]:
        d[c] = pd.to_numeric(d[c], errors="coerce")
    d = d.dropna(subset=["close"]).drop_duplicates("date").sort_values("date")
    return d.reset_index(drop=True)


def base_vol(bars: pd.DataFrame) -> pd.DataFrame:
    """Realized-volatility building blocks (annualized) for one symbol."""
    d = _prepare(bars)
    r = np.log(d["close"]).diff()
    d["ret_1"] = r
    r2 = r**2
    for w in (1, 5, 22, 66):  # HAR-style daily / weekly / monthly / quarterly components
        d[f"rv_{w}"] = np.sqrt(ANNUALIZE * r2.rolling(w).mean())
    hl = np.log(d["high"] / d["low"]).clip(lower=0)
    d["park_22"] = np.sqrt(ANNUALIZE * (hl**2).rolling(22).mean() / (4 * np.log(2)))
    d["ewma_vol"] = np.sqrt(ANNUALIZE * r2.ewm(alpha=1 - EWMA_LAMBDA, adjust=False).mean())
    return d


def add_features(bars: pd.DataFrame, market: pd.DataFrame, with_target: bool) -> pd.DataFrame:
    """Full feature frame for one symbol. ``market`` is the SPY bars over the same dates."""
    d = base_vol(bars)
    lv = np.log(d["volume"].clip(lower=1))
    d["vol_z"] = (lv - lv.rolling(22).mean()) / lv.rolling(22).std()
    logc = np.log(d["close"])
    d["ret_5"] = logc.diff(5)
    d["ret_22"] = logc.diff(22)
    d["dd_22"] = d["close"] / d["close"].rolling(22).max() - 1
    d["rv_ratio"] = d["rv_5"] / d["rv_66"]

    m = base_vol(market)[["date", "ret_1", "rv_5", "rv_22"]].rename(
        columns={"ret_1": "mkt_ret_1", "rv_5": "mkt_rv_5", "rv_22": "mkt_rv_22"}
    )
    d = d.merge(m, on="date", how="left")
    cov = d["ret_1"].rolling(66).cov(d["mkt_ret_1"])
    d["beta_66"] = cov / d["mkt_ret_1"].rolling(66).var()

    # A stock's own risk cut-offs: quantiles of its trailing realized weekly vol. rv_5 on day s is
    # exactly the realized target of day s-H, so these are the past labels' distribution and use no
    # future data. Serving uses the same columns, so training and serving cut-offs match.
    lrv5 = np.log(d["rv_5"].replace(0, np.nan))
    lo_q, hi_q = REGIME_QUANTILES
    d["regime_lo"] = np.exp(lrv5.rolling(REGIME_WINDOW, min_periods=REGIME_MIN_PERIODS).quantile(lo_q))
    d["regime_hi"] = np.exp(lrv5.rolling(REGIME_WINDOW, min_periods=REGIME_MIN_PERIODS).quantile(hi_q))

    d = d.replace([np.inf, -np.inf], np.nan)
    if with_target:
        r2 = d["ret_1"] ** 2
        future_mean = r2[::-1].rolling(H).mean()[::-1].shift(-1)  # days t+1 .. t+H
        d["y"] = np.log(np.sqrt(ANNUALIZE * future_mean).replace(0, np.nan))
    return d


def regime_of(vol: float | np.ndarray, lo: float | np.ndarray, hi: float | np.ndarray):
    """0 = LOW, 1 = NORMAL, 2 = HIGH."""
    return np.select([vol < lo, vol > hi], [0, 2], 1)


REGIME_NAMES = ["LOW", "NORMAL", "HIGH"]

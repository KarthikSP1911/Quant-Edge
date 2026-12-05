import sys
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


def make_bars(n: int, seed: int, start: str = "2020-01-01") -> pd.DataFrame:
    """Synthetic daily OHLCV (a random walk with changing volatility). Test data only."""
    rng = np.random.default_rng(seed)
    vol = 0.01 + 0.01 * (np.sin(np.arange(n) / 40) + 1)
    ret = rng.normal(0, vol)
    close = 100 * np.exp(np.cumsum(ret))
    spread = np.abs(rng.normal(0, vol)) * close
    return pd.DataFrame({
        "date": pd.bdate_range(start, periods=n).strftime("%Y-%m-%d"),
        "open": close * (1 + rng.normal(0, 0.002, n)),
        "high": close + spread,
        "low": close - spread,
        "close": close,
        "volume": rng.integers(1_000_000, 5_000_000, n).astype(float),
    })


@pytest.fixture
def bars():
    return make_bars(400, seed=1)


@pytest.fixture
def market():
    return make_bars(400, seed=2)

import numpy as np
import pandas as pd
import pytest
from fastapi.testclient import TestClient

from conftest import make_bars
from quantedge_ml.backtest import max_drawdown, run_backtest, signals, wilder_rsi

SECRET = "test-secret"


def _bars_from_closes(closes, start="2021-01-04"):
    """Deterministic bars (test data only): open = previous close, tight high/low."""
    closes = np.asarray(closes, dtype=float)
    opens = np.concatenate([[closes[0]], closes[:-1]])
    return pd.DataFrame({
        "date": pd.bdate_range(start, periods=len(closes)).strftime("%Y-%m-%d"),
        "open": opens,
        "high": np.maximum(opens, closes) * 1.001,
        "low": np.minimum(opens, closes) * 0.999,
        "close": closes,
        "volume": 1_000_000.0,
    })


def test_buy_and_hold_equals_price_ratio_minus_costs():
    bars = make_bars(300, seed=1)
    out = run_backtest(bars, bars, {"type": "BUY_AND_HOLD"}, capital=10_000,
                       commission_bps=10, slippage_bps=5)
    expected = 10_000 * bars["close"].iloc[-1] / (bars["open"].iloc[0] * 1.0005 * 1.001)
    assert out["metrics"]["finalEquity"] == pytest.approx(expected, abs=0.01)
    assert out["metrics"]["trades"] == 1
    assert out["metrics"]["exposure"] == 1.0
    # Same bars as the benchmark, so the benchmark matches exactly and beta is 1.
    assert out["benchmarkMetrics"]["finalEquity"] == out["metrics"]["finalEquity"]
    assert out["beta"] == pytest.approx(1.0)


def test_changing_future_bars_never_changes_the_past():
    bars = make_bars(400, seed=3)
    strategy = {"type": "SMA_CROSS", "fast": 10, "slow": 30}
    k = 250
    future_shock = bars.copy()
    future_shock.loc[k + 1:, ["open", "high", "low", "close"]] *= 1.5

    a = run_backtest(bars, bars, strategy)
    b = run_backtest(future_shock, bars, strategy)

    # Equity through the close of bar k only depends on bars 0..k.
    assert a["equityCurve"][: k + 1] == b["equityCurve"][: k + 1]
    cutoff = bars["date"].iloc[k]
    entries_a = [t["entryDate"] for t in a["trades"] if t["entryDate"] <= cutoff]
    entries_b = [t["entryDate"] for t in b["trades"] if t["entryDate"] <= cutoff]
    assert entries_a == entries_b


def test_sma_cross_fills_at_the_next_open():
    closes = list(np.linspace(120, 80, 60)) + list(np.linspace(81, 140, 60))
    bars = _bars_from_closes(closes)
    out = run_backtest(bars, bars, {"type": "SMA_CROSS", "fast": 5, "slow": 20}, slippage_bps=0)

    fast = bars["close"].rolling(5).mean()
    slow = bars["close"].rolling(20).mean()
    cross = int(np.flatnonzero((fast > slow) & slow.notna())[0])
    assert len(out["trades"]) == 1
    trade = out["trades"][0]
    assert trade["entryDate"] == bars["date"].iloc[cross + 1]
    assert trade["entryPrice"] == pytest.approx(bars["open"].iloc[cross + 1])
    assert trade["exitDate"] is None  # still long at the end


def test_rsi_band_and_breakout_latch_until_exit():
    bars = make_bars(400, seed=5)
    rsi_sig = signals(bars, {"type": "RSI_BAND", "period": 14, "buyBelow": 35, "sellAbove": 60})
    assert set(rsi_sig.unique()) <= {0.0, 1.0}
    rsi = wilder_rsi(bars["close"], 14)
    # Never long on a bar where RSI is above the exit level.
    assert not ((rsi > 60) & (rsi_sig == 1.0)).any()

    br_sig = signals(bars, {"type": "BREAKOUT", "lookback": 20, "exitLookback": 10})
    assert br_sig.iloc[:20].eq(0).all()  # no channel yet


def test_wilder_rsi_matches_the_frontend_and_backend():
    closes = pd.Series([44.34, 44.09, 44.15, 43.61, 44.33, 44.83, 45.10, 45.42, 45.84, 46.08,
                        45.89, 46.03, 45.61, 46.28, 46.28, 46.00, 46.03, 46.41, 46.22, 45.64,
                        46.21, 46.25, 45.71, 46.45, 45.78, 45.35, 44.03, 44.18, 44.22, 44.57,
                        43.42, 42.66, 43.13])
    # Same reference value as TechnicalIndicatorsTest (Java) and indicators.ts#computeRsi.
    assert wilder_rsi(closes, 14).iloc[-1] == pytest.approx(37.788771982057824, abs=1e-9)
    assert wilder_rsi(closes, 14).iloc[:15].isna().all()


def test_max_drawdown_depth_and_duration():
    depth, days = max_drawdown(np.array([100, 120, 90, 95, 130, 125.0]))
    assert depth == pytest.approx(-0.25)
    assert days == 2


def test_start_date_uses_earlier_bars_only_as_warm_up():
    bars = make_bars(400, seed=7)
    start = bars["date"].iloc[200]
    out = run_backtest(bars, bars, {"type": "SMA_CROSS", "fast": 20, "slow": 100}, start_date=start)
    assert out["startDate"] == start
    assert out["equityCurve"][0]["date"] == start
    assert len(out["equityCurve"]) == 200
    assert all(t["entryDate"] >= start for t in out["trades"])


# --- API ------------------------------------------------------------------------------------


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("ML_SHARED_SECRET", SECRET)
    from app.main import app

    return TestClient(app)


def _body(strategy, n=300):
    return {
        "strategy": strategy,
        "bars": make_bars(n, 1).to_dict(orient="records"),
        "benchmark": make_bars(n, 2).to_dict(orient="records"),
    }


def test_backtest_requires_the_key(client, monkeypatch):
    body = _body({"type": "BUY_AND_HOLD"})
    assert client.post("/v1/backtest/run", json=body).status_code == 401
    monkeypatch.delenv("ML_SHARED_SECRET")
    assert client.post("/v1/backtest/run", json=body, headers={"X-ML-Key": SECRET}).status_code == 503


def test_backtest_validates_the_strategy(client):
    headers = {"X-ML-Key": SECRET}
    bad = [
        {"type": "SMA_CROSS", "fast": 50, "slow": 20},
        {"type": "RSI_BAND", "buyBelow": 70, "sellAbove": 30},
        {"type": "MOON_SHOT"},
    ]
    for strategy in bad:
        assert client.post("/v1/backtest/run", json=_body(strategy), headers=headers).status_code == 422


def test_backtest_response_contract(client):
    r = client.post(
        "/v1/backtest/run",
        json=_body({"type": "RSI_BAND", "buyBelow": 30, "sellAbove": 70}),
        headers={"X-ML-Key": SECRET},
    )
    assert r.status_code == 200
    out = r.json()
    assert set(out) == {"startDate", "endDate", "metrics", "benchmarkMetrics", "beta", "alpha",
                        "equityCurve", "benchmarkCurve", "drawdownCurve", "trades"}
    assert {"totalReturn", "cagr", "sharpe", "sortino", "maxDrawdown", "winRate", "exposure"} <= set(out["metrics"])
    assert len(out["equityCurve"]) == 300

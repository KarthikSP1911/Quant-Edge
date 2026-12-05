"""Rule-based strategy backtester (long-only, all-in / all-out, one symbol).

Pure functions over daily bars (oldest first, columns date/open/high/low/close/volume). The
FastAPI layer in app/main.py validates requests and calls :func:`run_backtest`.

Execution model, chosen so a result can't peek at the future:

* Signals are computed with pandas over the full history passed in, using only data up to and
  including each bar's close.
* A signal decided at the close of day t is filled at the OPEN of day t+1. Buy-and-hold is the
  one exception: it is already long at the first simulated open.
* Buys fill at ``open * (1 + slippage)``, sells at ``open * (1 - slippage)``; commission is a
  fraction of the traded notional. Positions may be fractional (it's a paper simulation).
* Bars before ``start_date`` are warm-up only (indicators see them, the portfolio doesn't).
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field

import numpy as np
import pandas as pd

TRADING_DAYS = 252


# --- Indicators -----------------------------------------------------------------------------


def wilder_rsi(close: pd.Series, period: int = 14) -> pd.Series:
    """RSI with Wilder smoothing, identical to the frontend's computeRsi and the backend's
    TechnicalIndicators.rsi: averages seeded with the simple mean of the first ``period`` changes,
    first value emitted one bar later. NaN before that. No losses in the window reads 100."""
    values = close.to_numpy(dtype=float)
    out = np.full(len(values), np.nan)
    if len(values) < period + 2:
        return pd.Series(out, index=close.index)
    change = np.diff(values)
    gains = np.clip(change, 0, None)
    losses = np.clip(-change, 0, None)
    avg_gain = gains[:period].mean()
    avg_loss = losses[:period].mean()
    for i in range(period, len(change)):
        avg_gain = (avg_gain * (period - 1) + gains[i]) / period
        avg_loss = (avg_loss * (period - 1) + losses[i]) / period
        out[i + 1] = 100.0 if avg_loss == 0 else 100.0 - 100.0 / (1.0 + avg_gain / avg_loss)
    return pd.Series(out, index=close.index)


def _latch(enter: pd.Series, exit_: pd.Series) -> pd.Series:
    """1 from an entry signal until the next exit signal, else 0 (entry wins a same-bar tie)."""
    state = pd.Series(np.nan, index=enter.index)
    state[exit_.fillna(False)] = 0.0
    state[enter.fillna(False)] = 1.0
    return state.ffill().fillna(0.0)


def signals(bars: pd.DataFrame, strategy: dict) -> pd.Series:
    """Desired position (1 = long, 0 = flat) at each bar's close."""
    close = bars["close"]
    kind = strategy["type"]
    if kind == "BUY_AND_HOLD":
        return pd.Series(1.0, index=bars.index)
    if kind == "SMA_CROSS":
        fast = close.rolling(strategy["fast"]).mean()
        slow = close.rolling(strategy["slow"]).mean()
        return (fast > slow).astype(float).where(slow.notna(), 0.0)
    if kind == "RSI_BAND":
        rsi = wilder_rsi(close, strategy.get("period", 14))
        return _latch(rsi < strategy["buyBelow"], rsi > strategy["sellAbove"])
    if kind == "BREAKOUT":
        # Donchian channel of the PREVIOUS n bars, so today's bar can break it.
        upper = bars["high"].rolling(strategy["lookback"]).max().shift(1)
        lower = bars["low"].rolling(strategy["exitLookback"]).min().shift(1)
        return _latch(close > upper, close < lower)
    raise ValueError(f"unknown strategy type: {kind}")


# --- Simulation -----------------------------------------------------------------------------


@dataclass
class Trade:
    entry_date: str
    entry_price: float
    exit_date: str | None = None
    exit_price: float | None = None
    ret: float | None = None  # net of costs, None while open


@dataclass
class Simulation:
    dates: list[str]
    equity: np.ndarray
    in_market: np.ndarray  # held a position at that bar's close
    trades: list[Trade] = field(default_factory=list)


def simulate(
    bars: pd.DataFrame,
    target: pd.Series,
    start: int,
    capital: float,
    commission: float,
    slippage: float,
    long_from_start: bool = False,
) -> Simulation:
    """Walks bars[start:], trading at each open toward the position signalled at the prior close."""
    opens = bars["open"].to_numpy(dtype=float)
    closes = bars["close"].to_numpy(dtype=float)
    want = target.to_numpy(dtype=float)
    dates = bars["date"].astype(str).str[:10].tolist()

    cash, shares, cost_basis = capital, 0.0, 0.0
    trades: list[Trade] = []
    equity, in_market = [], []
    for i in range(start, len(bars)):
        long = long_from_start if i == start else want[i - 1] >= 0.5
        if long and shares == 0.0:
            price = opens[i] * (1 + slippage)
            shares = cash / (price * (1 + commission))
            cost_basis, cash = cash, 0.0
            trades.append(Trade(entry_date=dates[i], entry_price=round(price, 6)))
        elif not long and shares > 0.0:
            price = opens[i] * (1 - slippage)
            cash = shares * price * (1 - commission)
            shares = 0.0
            t = trades[-1]
            t.exit_date, t.exit_price, t.ret = dates[i], round(price, 6), cash / cost_basis - 1
        equity.append(cash + shares * closes[i])
        in_market.append(shares > 0.0)
    return Simulation(dates[start:], np.asarray(equity), np.asarray(in_market), trades)


# --- Metrics --------------------------------------------------------------------------------


def _round(x: float | None, digits: int = 6) -> float | None:
    if x is None or not math.isfinite(x):
        return None
    return round(float(x), digits)


def max_drawdown(equity: np.ndarray) -> tuple[float, int]:
    """Deepest peak-to-trough fall (<= 0) and the longest run of bars spent below a prior peak."""
    peaks = np.maximum.accumulate(equity)
    dd = equity / peaks - 1.0
    longest = run = 0
    for below in dd < 0:
        run = run + 1 if below else 0
        longest = max(longest, run)
    return float(dd.min()), longest


def metrics(sim: Simulation, capital: float) -> dict:
    eq = sim.equity
    rets = np.diff(np.concatenate([[capital], eq])) / np.concatenate([[capital], eq[:-1]])
    years = (pd.Timestamp(sim.dates[-1]) - pd.Timestamp(sim.dates[0])).days / 365.25
    growth = eq[-1] / capital
    cagr = growth ** (1 / years) - 1 if years > 0 and growth > 0 else None
    std = rets.std(ddof=1) if len(rets) > 1 else 0.0
    downside = math.sqrt(np.mean(np.minimum(rets, 0) ** 2)) if len(rets) else 0.0
    mdd, mdd_days = max_drawdown(eq)
    closed = [t for t in sim.trades if t.ret is not None]
    wins = [t for t in closed if t.ret > 0]
    return {
        "totalReturn": _round(growth - 1),
        "cagr": _round(cagr),
        "annualVol": _round(std * math.sqrt(TRADING_DAYS)),
        "sharpe": _round(rets.mean() / std * math.sqrt(TRADING_DAYS) if std > 0 else None, 4),
        "sortino": _round(rets.mean() / downside * math.sqrt(TRADING_DAYS) if downside > 0 else None, 4),
        "maxDrawdown": _round(mdd),
        "maxDrawdownDays": mdd_days,
        "calmar": _round(cagr / abs(mdd) if cagr is not None and mdd < 0 else None, 4),
        "trades": len(sim.trades),
        "winRate": _round(len(wins) / len(closed) if closed else None, 4),
        "avgTradeReturn": _round(float(np.mean([t.ret for t in closed])) if closed else None),
        "exposure": _round(float(sim.in_market.mean()), 4),
        "finalEquity": _round(float(eq[-1]), 2),
    }


def beta_alpha(strategy: Simulation, benchmark: Simulation) -> tuple[float | None, float | None]:
    """OLS beta of daily strategy returns on benchmark returns over shared dates, and the
    annualized alpha (intercept x 252)."""
    s = pd.Series(strategy.equity, index=strategy.dates).pct_change()
    b = pd.Series(benchmark.equity, index=benchmark.dates).pct_change()
    joined = pd.concat([s, b], axis=1, join="inner").dropna()
    if len(joined) < 20 or joined.iloc[:, 1].var() == 0:
        return None, None
    beta = joined.iloc[:, 0].cov(joined.iloc[:, 1]) / joined.iloc[:, 1].var()
    alpha = (joined.iloc[:, 0].mean() - beta * joined.iloc[:, 1].mean()) * TRADING_DAYS
    return _round(beta, 4), _round(alpha)


# --- Entry point ----------------------------------------------------------------------------


def _start_index(bars: pd.DataFrame, start_date: str | None) -> int:
    if not start_date:
        return 0
    idx = np.flatnonzero(bars["date"].astype(str).str[:10].to_numpy() >= start_date)
    if len(idx) == 0:
        raise ValueError("startDate is after the last bar")
    return int(idx[0])


def _curve(dates: list[str], values: np.ndarray, digits: int = 2) -> list[dict]:
    return [{"date": d, "value": round(float(v), digits)} for d, v in zip(dates, values)]


def run_backtest(
    bars: pd.DataFrame,
    benchmark: pd.DataFrame,
    strategy: dict,
    start_date: str | None = None,
    capital: float = 10_000.0,
    commission_bps: float = 0.0,
    slippage_bps: float = 5.0,
) -> dict:
    bars = bars.sort_values("date").reset_index(drop=True)
    benchmark = benchmark.sort_values("date").reset_index(drop=True)
    commission, slippage = commission_bps / 10_000, slippage_bps / 10_000

    start = _start_index(bars, start_date)
    if len(bars) - start < 2:
        raise ValueError("need at least 2 bars on or after startDate")
    buy_hold = strategy["type"] == "BUY_AND_HOLD"
    sim = simulate(bars, signals(bars, strategy), start, capital, commission, slippage, buy_hold)

    # Benchmark: buy-and-hold over the same window, same costs.
    bench_start = _start_index(benchmark, sim.dates[0])
    bench = simulate(
        benchmark, pd.Series(1.0, index=benchmark.index), bench_start, capital, commission, slippage, True
    )
    beta, alpha = beta_alpha(sim, bench)
    drawdown = sim.equity / np.maximum.accumulate(sim.equity) - 1.0

    return {
        "startDate": sim.dates[0],
        "endDate": sim.dates[-1],
        "metrics": metrics(sim, capital),
        "benchmarkMetrics": metrics(bench, capital),
        "beta": beta,
        "alpha": alpha,
        "equityCurve": _curve(sim.dates, sim.equity),
        "benchmarkCurve": _curve(bench.dates, bench.equity),
        "drawdownCurve": _curve(sim.dates, drawdown, 6),
        "trades": [
            {
                "entryDate": t.entry_date,
                "entryPrice": t.entry_price,
                "exitDate": t.exit_date,
                "exitPrice": t.exit_price,
                "returnPct": _round(t.ret),
            }
            for t in sim.trades
        ],
    }

# Strategy backtester

The `/backtest` page tests a rule-based trading strategy on one stock's daily price history and
compares it with buying and holding SPY over the same window. It answers "would this rule have
beaten the market, and at what risk?" before anyone paper-trades it.

It is part of the optional ML service: the simulation runs in `ml/` (pandas), so it needs
`ML_ENABLED=true`. With the flag off, `POST /api/v1/backtests` returns 503 and the page says
backtesting is not enabled. It adds no env vars of its own.

Results are simulated on historical data. They don't predict future returns, and nothing here is
investment advice.

## Strategies

All are long-only and all-in / all-out on a single stock.

| Type           | Parameters (allowed range)                                              | Rule                                                                                                                 |
| -------------- | ----------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| `SMA_CROSS`    | `fast` 2–200, `slow` 3–400, `fast < slow`                               | Long while the fast SMA of closes is above the slow SMA, flat otherwise                                              |
| `RSI_BAND`     | `period` 2–50 (default 14), `buyBelow` / `sellAbove` 1–99, `buy < sell` | Buy when RSI(period) drops below `buyBelow`, hold until it rises above `sellAbove`                                   |
| `BREAKOUT`     | `lookback` 5–252, `exitLookback` 2–252                                  | Donchian: buy on a close above the prior `lookback`-day high, sell on a close below the prior `exitLookback`-day low |
| `BUY_AND_HOLD` | none                                                                    | Long from the first open to the end: the baseline every strategy should beat                                         |

The ranges are checked three times, with the same bounds: in the form
(`frontend/src/lib/utils/backtest.ts`), in the backend (`StrategySpec.validate()`, 400 on failure)
and in the ML service (pydantic, 422 → 400).

RSI uses Wilder smoothing and matches the chart's RSI and the RSI-cross alerts exactly (the same
textbook test value is asserted in TypeScript, Java and Python).

## Execution model

Chosen so a result can't use information it wouldn't have had:

- **Signal at the close, fill at the next open.** A signal computed from day t's close trades at
  day t+1's open. A test changes every bar after a date and checks that no earlier signal, trade
  or equity value moves.
- **Warm-up.** The backend sends up to 400 extra bars before the start date so indicators are
  ready on day one. The portfolio starts at the first bar on or after the start date.
- **Costs.** Buys fill at `open × (1 + slippage)`, sells at `open × (1 − slippage)`, and
  commission is a fraction of the traded amount. Defaults: 5 bps slippage, 0 commission, $10,000
  capital. Positions can be fractional.
- **Benchmark.** SPY bought at the first open of the window and held, with the same capital and
  costs.

## Metrics

Each run reports the same set for the strategy and for SPY. Daily returns, 252 trading days a
year, risk-free rate 0.

| Metric                                | Meaning                                                                   |
| ------------------------------------- | ------------------------------------------------------------------------- |
| `totalReturn`, `cagr`                 | Growth over the window, and its compound annual rate                      |
| `annualVol`                           | Annualized standard deviation of daily returns                            |
| `sharpe`, `sortino`                   | Annualized mean return over total / downside volatility                   |
| `maxDrawdown`, `maxDrawdownDays`      | Deepest peak-to-trough fall, and the longest stretch below a prior peak   |
| `calmar`                              | CAGR over the absolute max drawdown                                       |
| `trades`, `winRate`, `avgTradeReturn` | Round trips opened; share and average return of closed ones, after costs  |
| `exposure`                            | Share of days holding the stock                                           |
| `beta`, `alpha`                       | OLS regression of daily strategy returns on SPY returns; alpha annualized |

Metrics that can't be defined for a run (for example a win rate with no closed trades) are `null`
and shown as "—".

## Flow

```mermaid
sequenceDiagram
    participant UI as /backtest page
    participant API as BacktestController / BacktestService
    participant Bars as DailyBarsService (Redis, then Twelve Data)
    participant ML as ML service (POST /v1/backtest/run)
    participant DB as PostgreSQL (backtest_runs)

    UI->>API: POST /api/v1/backtests {symbol, strategy, startDate, endDate, costs}
    API->>API: validate symbol, parameters, window (≤ 10 years, end not in the future)
    API->>Bars: daily bars for the symbol and SPY (cache-first)
    API->>ML: bars + warm-up, SPY window, strategy (X-ML-Key)
    ML-->>API: metrics, curves, trades
    API->>DB: save the run, keep the newest 50 per user
    API-->>UI: the saved run
    UI->>API: GraphQL backtestRuns / backtestRun (history rail, reopening a run)
```

- **Cache-first.** Bars come from the same `chart:{symbol}:1day-history` Redis entry as the price
  history and the time machine, so a backtest on a stock someone already looked at today makes
  no external call.
- **The ML service stays stateless.** It never fetches data; the backend sends the bars and
  stores the result.
- **Audited.** Each run is recorded in the audit log as `BACKTEST_RUN`.

## API

| Surface                         | What                                                                                                                                                                                                        |
| ------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `POST /api/v1/backtests` (REST) | Run and save a backtest. 400 for invalid input or too little history (fewer than 30 trading days in the window), 404 for an unknown symbol, 502 when the ML service or price data fails, 503 when ML is off |
| `backtestRuns(limit)` (GraphQL) | The caller's latest runs, newest first (default 20)                                                                                                                                                         |
| `backtestRun(id)` (GraphQL)     | One of the caller's runs, or null                                                                                                                                                                           |
| `POST /v1/backtest/run` (ML)    | Internal, backend only, `X-ML-Key` required                                                                                                                                                                 |

Request body (`strategy` is a union on `type`; omitted costs take the defaults above):

```json
{
  "symbol": "AAPL",
  "strategy": { "type": "SMA_CROSS", "fast": 20, "slow": 50 },
  "startDate": "2023-01-03",
  "endDate": "2025-12-31",
  "initialCapital": 10000,
  "commissionBps": 0,
  "slippageBps": 5
}
```

## Storage

`backtest_runs` (migration V28): `user_id` (cascade delete), `symbol`, `strategy_type`, and three
JSONB columns: `strategy_json`, `params_json` (window and costs as requested) and `result_json`
(the ML response as returned). Indexed on `(user_id, created_at DESC)`. Only the newest 50 runs
per user are kept.

## Limits

- **Survivorship bias.** The stock list only holds companies that exist today, so any backtest
  over it looks better than reality would have.
- **Daily bars only.** Prices are the data provider's daily bars as returned, fills happen at the
  open (so overnight gaps are taken in full), and dividends are not added back. There is no short
  selling or leverage.
- **One stock at a time.** There's no portfolio-level backtest.

## Code

| Layer    | Files                                                                                                          |
| -------- | -------------------------------------------------------------------------------------------------------------- |
| ML       | `ml/quantedge_ml/backtest.py` (engine), `ml/app/main.py` (endpoint), `ml/tests/test_backtest.py`               |
| Backend  | `BacktestService`, `BacktestController`, `BacktestResolver`, `MlBacktestClient`, `StrategySpec`, `BacktestRun` |
| Frontend | `app/(app)/backtest/page.tsx`, `components/backtest/*`, `hooks/useBacktests.ts`, `lib/graphql/backtest.ts`     |

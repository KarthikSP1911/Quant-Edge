// Mirrors the backend's BacktestRun GraphQL type and POST /api/v1/backtests
// (backend/src/main/resources/graphql/schema.graphqls, BacktestRunResponse.java).

export type StrategyType = 'SMA_CROSS' | 'RSI_BAND' | 'BREAKOUT' | 'BUY_AND_HOLD'

/** Sent to the backend: a `type` plus that type's parameters. */
export type StrategySpec =
  | { type: 'SMA_CROSS'; fast: number; slow: number }
  | { type: 'RSI_BAND'; period: number; buyBelow: number; sellAbove: number }
  | { type: 'BREAKOUT'; lookback: number; exitLookback: number }
  | { type: 'BUY_AND_HOLD' }

/** As read back: every parameter field, null where it doesn't apply. */
export interface BacktestStrategy {
  type: StrategyType
  fast: number | null
  slow: number | null
  period: number | null
  buyBelow: number | null
  sellAbove: number | null
  lookback: number | null
  exitLookback: number | null
}

/** Returns and drawdowns are fractions (0.12 = 12%); null when undefined for the run. */
export interface BacktestMetrics {
  totalReturn: number | null
  cagr: number | null
  annualVol: number | null
  sharpe: number | null
  sortino: number | null
  maxDrawdown: number | null
  maxDrawdownDays: number | null
  calmar: number | null
  trades: number | null
  winRate: number | null
  avgTradeReturn: number | null
  exposure: number | null
  finalEquity: number | null
}

export interface BacktestPoint {
  date: string
  value: number
}

export interface BacktestTrade {
  entryDate: string
  entryPrice: number
  exitDate: string | null
  exitPrice: number | null
  returnPct: number | null
}

export interface BacktestResult {
  startDate: string
  endDate: string
  metrics: BacktestMetrics
  benchmarkMetrics: BacktestMetrics
  beta: number | null
  alpha: number | null
  equityCurve: BacktestPoint[]
  benchmarkCurve: BacktestPoint[]
  drawdownCurve: BacktestPoint[]
  trades: BacktestTrade[]
}

export interface BacktestRun {
  id: string
  symbol: string
  strategy: BacktestStrategy
  requestedStartDate: string
  requestedEndDate: string
  initialCapital: number
  commissionBps: number
  slippageBps: number
  createdAt: string
  result: BacktestResult
}

/** The history rail only needs the headline numbers. */
export interface BacktestRunSummary {
  id: string
  symbol: string
  strategy: BacktestStrategy
  createdAt: string
  result: {
    startDate: string
    endDate: string
    metrics: Pick<BacktestMetrics, 'totalReturn' | 'sharpe' | 'maxDrawdown'>
    benchmarkMetrics: Pick<BacktestMetrics, 'totalReturn'>
  }
}

export interface RunBacktestInput {
  symbol: string
  strategy: StrategySpec
  startDate: string
  endDate: string
  initialCapital?: number
  commissionBps?: number
  slippageBps?: number
}

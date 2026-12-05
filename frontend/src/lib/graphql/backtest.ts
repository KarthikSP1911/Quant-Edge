import type { BacktestRun, BacktestRunSummary, RunBacktestInput } from '@/types/backtest'
import { graphqlRequest } from './client'
import { apiRequest } from '@/lib/api/client'

const STRATEGY_FIELDS = `
  strategy { type fast slow period buyBelow sellAbove lookback exitLookback }
`

const METRIC_FIELDS = `
  totalReturn cagr annualVol sharpe sortino maxDrawdown maxDrawdownDays calmar
  trades winRate avgTradeReturn exposure finalEquity
`

const BACKTEST_RUNS_QUERY = /* GraphQL */ `
  query BacktestRuns($limit: Int) {
    backtestRuns(limit: $limit) {
      id
      symbol
      ${STRATEGY_FIELDS}
      createdAt
      result {
        startDate
        endDate
        metrics { totalReturn sharpe maxDrawdown }
        benchmarkMetrics { totalReturn }
      }
    }
  }
`

const BACKTEST_RUN_QUERY = /* GraphQL */ `
  query BacktestRun($id: ID!) {
    backtestRun(id: $id) {
      id
      symbol
      ${STRATEGY_FIELDS}
      requestedStartDate
      requestedEndDate
      initialCapital
      commissionBps
      slippageBps
      createdAt
      result {
        startDate
        endDate
        metrics { ${METRIC_FIELDS} }
        benchmarkMetrics { ${METRIC_FIELDS} }
        beta
        alpha
        equityCurve { date value }
        benchmarkCurve { date value }
        drawdownCurve { date value }
        trades { entryDate entryPrice exitDate exitPrice returnPct }
      }
    }
  }
`

export async function fetchBacktestRuns(limit = 20): Promise<BacktestRunSummary[]> {
  const data = await graphqlRequest<{ backtestRuns: BacktestRunSummary[] }>(BACKTEST_RUNS_QUERY, {
    limit,
  })
  return data.backtestRuns
}

export async function fetchBacktestRun(id: string): Promise<BacktestRun | null> {
  const data = await graphqlRequest<{ backtestRun: BacktestRun | null }>(BACKTEST_RUN_QUERY, { id })
  return data.backtestRun
}

// Running one creates a saved row, so it's a REST write (CLAUDE.md API Design Rules).
export function runBacktest(input: RunBacktestInput): Promise<BacktestRun> {
  return apiRequest<BacktestRun>('/api/v1/backtests', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}

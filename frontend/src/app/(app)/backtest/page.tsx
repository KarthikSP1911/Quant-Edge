'use client'

import { Suspense, useState } from 'react'
import { useSearchParams } from 'next/navigation'
import { ApiError } from '@/lib/api/client'
import { useBacktestRun, useRunBacktest } from '@/hooks/useBacktests'
import { describeStrategy } from '@/lib/utils/backtest'
import { formatPrice } from '@/lib/utils/format'
import StrategyForm from '@/components/backtest/StrategyForm'
import BacktestMetricsGrid from '@/components/backtest/BacktestMetricsGrid'
import EquityCurveChart from '@/components/backtest/EquityCurveChart'
import TradesTable from '@/components/backtest/TradesTable'
import RunHistory from '@/components/backtest/RunHistory'

function BacktestWorkspace() {
  const initialSymbol = useSearchParams().get('symbol')?.toUpperCase() ?? undefined
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const runBacktest = useRunBacktest()
  const { data: run, isFetching, isError: loadFailed } = useBacktestRun(selectedId)

  const runError = runBacktest.error
  const mlDisabled = runError instanceof ApiError && runError.status === 503

  return (
    <div className="grid gap-6 lg:grid-cols-[320px_minmax(0,1fr)]">
      <aside className="flex flex-col gap-6">
        <StrategyForm
          initialSymbol={initialSymbol}
          running={runBacktest.isPending}
          onRun={(input) =>
            runBacktest.mutate(input, { onSuccess: (saved) => setSelectedId(saved.id) })
          }
        />
        <RunHistory selectedId={selectedId} onSelect={setSelectedId} />
      </aside>

      <section className="flex min-w-0 flex-col gap-4">
        {mlDisabled && (
          <div className="rounded-lg border border-[var(--color-border)] p-5 text-sm text-[var(--color-text-secondary)]">
            Backtesting is not enabled on this server (ML_ENABLED=false).
          </div>
        )}
        {runError && !mlDisabled && (
          <div className="rounded-lg border border-[var(--color-loss)]/40 bg-red-50 p-4 text-sm text-[var(--color-loss)]">
            {runError.message || 'The backtest failed.'}
          </div>
        )}
        {runBacktest.isPending && (
          <div className="h-96 animate-pulse rounded-lg border border-[var(--color-border)] bg-[var(--color-sidebar-hover)]" />
        )}
        {!runBacktest.isPending && selectedId && !run && isFetching && (
          <div className="h-96 animate-pulse rounded-lg border border-[var(--color-border)] bg-[var(--color-sidebar-hover)]" />
        )}
        {!runBacktest.isPending && loadFailed && !run && (
          <div className="rounded-lg border border-[var(--color-border)] p-5 text-sm text-[var(--color-text-secondary)]">
            Could not load that run.
          </div>
        )}
        {!runBacktest.isPending && !selectedId && !runError && (
          <div className="flex h-64 items-center justify-center rounded-lg border border-dashed border-[var(--color-border)] p-6 text-center text-sm text-[var(--color-text-secondary)]">
            Pick a stock and a strategy, then run it to see how it would have done against simply
            holding SPY.
          </div>
        )}

        {!runBacktest.isPending && run && (
          <>
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h2 className="text-lg font-semibold text-[var(--color-text-primary)]">
                {run.symbol} · {describeStrategy(run.strategy)}
              </h2>
              <p className="text-xs text-[var(--color-text-secondary)]">
                {run.result.startDate} → {run.result.endDate} · {formatPrice(run.initialCapital)}{' '}
                start · {run.commissionBps} bps commission · {run.slippageBps} bps slippage
              </p>
            </div>
            <EquityCurveChart result={run.result} />
            <BacktestMetricsGrid result={run.result} />
            <div className="flex flex-col gap-2">
              <h3 className="text-sm font-semibold text-[var(--color-text-primary)]">
                Trades ({run.result.trades.length})
              </h3>
              <TradesTable trades={run.result.trades} />
            </div>
          </>
        )}
      </section>
    </div>
  )
}

export default function BacktestPage() {
  return (
    <div className="flex flex-col gap-6">
      <div>
        <h1 className="text-xl font-semibold text-[var(--color-text-primary)]">
          Strategy backtester
        </h1>
        <p className="max-w-3xl text-sm text-[var(--color-text-secondary)]">
          Test a rule-based strategy on up to 10 years of daily prices. Signals are taken at each
          day&apos;s close and filled at the next day&apos;s open, with slippage and commission, and
          every run is compared with buying and holding SPY over the same window.
        </p>
        <p className="mt-2 max-w-3xl text-xs text-[var(--color-text-muted)]">
          Simulated on historical data. Past results don&apos;t predict future returns, the stock
          list has survivorship bias (it only holds companies that exist today), and nothing here is
          investment advice.
        </p>
      </div>
      <Suspense fallback={null}>
        <BacktestWorkspace />
      </Suspense>
    </div>
  )
}

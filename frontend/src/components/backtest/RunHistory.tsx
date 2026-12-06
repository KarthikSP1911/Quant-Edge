'use client'

import { useBacktestRuns } from '@/hooks/useBacktests'
import { describeStrategy, formatPct } from '@/lib/utils/backtest'

interface RunHistoryProps {
  selectedId: string | null
  onSelect: (id: string) => void
}

export default function RunHistory({ selectedId, onSelect }: RunHistoryProps) {
  const { data: runs, isPending, isError } = useBacktestRuns()

  return (
    <div className="flex flex-col gap-2">
      <h2 className="text-sm font-semibold text-[var(--color-text-primary)]">Recent runs</h2>
      {isPending && (
        <div className="h-24 animate-pulse rounded-lg bg-[var(--color-sidebar-hover)]" />
      )}
      {isError && (
        <p className="text-xs text-[var(--color-text-secondary)]">Couldn&apos;t load your runs.</p>
      )}
      {runs?.length === 0 && (
        <p className="text-xs text-[var(--color-text-secondary)]">
          Runs you make are saved here (the latest 50).
        </p>
      )}
      <ul className="flex flex-col gap-1.5">
        {runs?.map((run) => {
          const s = run.result.metrics.totalReturn
          const b = run.result.benchmarkMetrics.totalReturn
          return (
            <li key={run.id}>
              <button
                type="button"
                onClick={() => onSelect(run.id)}
                aria-current={run.id === selectedId}
                className={`w-full rounded-md border px-3 py-2 text-left transition-colors ${
                  run.id === selectedId
                    ? 'border-[var(--color-accent-blue)] bg-[var(--color-accent-light)]'
                    : 'border-[var(--color-border)] bg-[var(--color-card-bg)] hover:bg-[var(--color-sidebar-hover)]'
                }`}
              >
                <div className="flex items-center justify-between gap-2 text-sm">
                  <span className="font-medium text-[var(--color-text-primary)]">{run.symbol}</span>
                  <span
                    className={`font-medium tabular-nums ${
                      s != null && s >= 0
                        ? 'text-[var(--color-profit)]'
                        : 'text-[var(--color-loss)]'
                    }`}
                  >
                    {formatPct(s)}
                  </span>
                </div>
                <div className="flex items-center justify-between gap-2 text-xs text-[var(--color-text-secondary)]">
                  <span className="truncate">{describeStrategy(run.strategy)}</span>
                  <span className="shrink-0">SPY {formatPct(b)}</span>
                </div>
                <div className="text-xs text-[var(--color-text-muted)]">
                  {run.result.startDate} → {run.result.endDate}
                </div>
              </button>
            </li>
          )
        })}
      </ul>
    </div>
  )
}

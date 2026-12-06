import { formatPct, formatRatio } from '@/lib/utils/backtest'
import { formatPrice } from '@/lib/utils/format'
import type { BacktestMetrics, BacktestResult } from '@/types/backtest'

interface Row {
  label: string
  hint: string
  value: (m: BacktestMetrics) => string
  /** Which side is "better", for highlighting; undefined = not comparable. */
  better?: (m: BacktestMetrics) => number | null
}

const ROWS: Row[] = [
  {
    label: 'Total return',
    hint: 'Growth of capital over the window',
    value: (m) => formatPct(m.totalReturn),
    better: (m) => m.totalReturn,
  },
  {
    label: 'CAGR',
    hint: 'Compound annual growth rate',
    value: (m) => formatPct(m.cagr),
    better: (m) => m.cagr,
  },
  {
    label: 'Sharpe',
    hint: 'Annualized return per unit of volatility (risk-free rate 0)',
    value: (m) => formatRatio(m.sharpe),
    better: (m) => m.sharpe,
  },
  {
    label: 'Sortino',
    hint: 'Like Sharpe, but only downside volatility counts',
    value: (m) => formatRatio(m.sortino),
    better: (m) => m.sortino,
  },
  {
    label: 'Max drawdown',
    hint: 'Worst peak-to-trough fall',
    value: (m) => formatPct(m.maxDrawdown),
    better: (m) => m.maxDrawdown,
  },
  {
    label: 'Volatility',
    hint: 'Annualized standard deviation of daily returns',
    value: (m) => formatPct(m.annualVol, 1).replace('+', ''),
  },
  {
    label: 'Time in market',
    hint: 'Share of days holding the stock',
    value: (m) => formatPct(m.exposure, 0).replace('+', ''),
  },
  { label: 'Trades', hint: 'Round trips opened', value: (m) => String(m.trades ?? '—') },
  {
    label: 'Win rate',
    hint: 'Closed trades that made money after costs',
    value: (m) => formatPct(m.winRate, 0).replace('+', ''),
  },
  {
    label: 'Final equity',
    hint: 'Ending value of the account',
    value: (m) => (m.finalEquity === null ? '—' : formatPrice(m.finalEquity)),
  },
]

export default function BacktestMetricsGrid({ result }: { result: BacktestResult }) {
  return (
    <div className="overflow-x-auto rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)]">
      <table className="w-full text-sm">
        <thead>
          <tr className="border-b border-[var(--color-border)] text-left text-xs font-medium tracking-wide text-[var(--color-text-secondary)] uppercase">
            <th className="px-4 py-2.5">Metric</th>
            <th className="px-4 py-2.5 text-right">Strategy</th>
            <th className="px-4 py-2.5 text-right">SPY buy &amp; hold</th>
          </tr>
        </thead>
        <tbody>
          {ROWS.map((row) => {
            const s = row.better?.(result.metrics)
            const b = row.better?.(result.benchmarkMetrics)
            const wins = s != null && b != null && s > b
            return (
              <tr key={row.label} className="border-b border-[var(--color-border)] last:border-b-0">
                <td className="px-4 py-2 text-[var(--color-text-primary)]" title={row.hint}>
                  {row.label}
                </td>
                <td
                  className={`px-4 py-2 text-right font-medium tabular-nums ${
                    wins ? 'text-[var(--color-profit)]' : 'text-[var(--color-text-primary)]'
                  }`}
                >
                  {row.value(result.metrics)}
                </td>
                <td className="px-4 py-2 text-right text-[var(--color-text-secondary)] tabular-nums">
                  {row.value(result.benchmarkMetrics)}
                </td>
              </tr>
            )
          })}
          <tr>
            <td
              className="px-4 py-2 text-[var(--color-text-primary)]"
              title="OLS regression of daily strategy returns on SPY returns"
            >
              Beta / alpha vs SPY
            </td>
            <td className="px-4 py-2 text-right font-medium text-[var(--color-text-primary)] tabular-nums">
              {formatRatio(result.beta)} / {formatPct(result.alpha)}
            </td>
            <td className="px-4 py-2 text-right text-[var(--color-text-secondary)]">1.00 / —</td>
          </tr>
        </tbody>
      </table>
    </div>
  )
}

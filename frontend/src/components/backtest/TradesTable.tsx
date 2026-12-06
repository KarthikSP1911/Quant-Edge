import { formatPct } from '@/lib/utils/backtest'
import { formatPrice } from '@/lib/utils/format'
import type { BacktestTrade } from '@/types/backtest'

export default function TradesTable({ trades }: { trades: BacktestTrade[] }) {
  if (trades.length === 0) {
    return (
      <p className="rounded-lg border border-dashed border-[var(--color-border)] py-6 text-center text-sm text-[var(--color-text-secondary)]">
        The strategy never entered a position in this window.
      </p>
    )
  }
  return (
    <div className="max-h-80 overflow-auto rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)]">
      <table className="w-full text-sm">
        <thead className="sticky top-0 bg-[var(--color-card-bg)]">
          <tr className="border-b border-[var(--color-border)] text-left text-xs font-medium tracking-wide text-[var(--color-text-secondary)] uppercase">
            <th className="px-4 py-2.5">Entry</th>
            <th className="px-4 py-2.5 text-right">Buy fill</th>
            <th className="px-4 py-2.5">Exit</th>
            <th className="px-4 py-2.5 text-right">Sell fill</th>
            <th className="px-4 py-2.5 text-right">Return</th>
          </tr>
        </thead>
        <tbody>
          {trades.map((t) => (
            <tr key={t.entryDate} className="border-b border-[var(--color-border)] last:border-b-0">
              <td className="px-4 py-2 text-[var(--color-text-primary)]">{t.entryDate}</td>
              <td className="px-4 py-2 text-right tabular-nums">{formatPrice(t.entryPrice)}</td>
              <td className="px-4 py-2 text-[var(--color-text-primary)]">
                {t.exitDate ?? <span className="text-[var(--color-text-muted)]">open</span>}
              </td>
              <td className="px-4 py-2 text-right tabular-nums">{formatPrice(t.exitPrice)}</td>
              <td
                className={`px-4 py-2 text-right font-medium tabular-nums ${
                  t.returnPct == null
                    ? 'text-[var(--color-text-muted)]'
                    : t.returnPct >= 0
                      ? 'text-[var(--color-profit)]'
                      : 'text-[var(--color-loss)]'
                }`}
              >
                {formatPct(t.returnPct)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

'use client'

import Link from 'next/link'
import { usePortfolioRisk } from '@/hooks/useRisk'
import RiskBadge from './RiskBadge'
import { formatPrice } from '@/lib/utils/format'
import { formatVol } from '@/lib/utils/risk'

const CORRELATION_NOTE = {
  MEASURED: 'Uses each pair’s correlation over the last 66 trading days.',
  ASSUMED_FULL:
    'No correlation snapshot yet, so holdings are assumed to move together (worst case).',
  NONE: '',
} as const

/** Dashboard card: forecast portfolio volatility, 1-day VaR and holdings ranked by forecast risk. */
export default function PortfolioRiskCard() {
  const { data: risk } = usePortfolioRisk()
  if (!risk || risk.predictedVol === null || risk.valueAtRisk95 === null) return null

  const ranked = risk.holdings.filter((h) => h.forecast).slice(0, 5)
  const uncovered = risk.totalValue - risk.coveredValue

  return (
    <section>
      <div className="mb-4 flex items-baseline justify-between gap-2">
        <h2 className="text-lg font-semibold text-[var(--color-text-primary)]">
          AI portfolio risk
        </h2>
        <Link href="/model" className="text-xs text-[var(--color-accent-blue)] hover:underline">
          About the model
        </Link>
      </div>
      <div className="rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-5">
        {risk.newlyHighRisk.length > 0 && (
          <div className="mb-4 rounded-md border border-[var(--color-loss)]/30 bg-[rgba(220,38,38,0.06)] px-3 py-2 text-sm text-[var(--color-loss)]">
            Turned high-risk since the last forecast: {risk.newlyHighRisk.join(', ')}
          </div>
        )}

        <div className="grid grid-cols-2 gap-4">
          <div>
            <div className="text-xs text-[var(--color-text-secondary)]">
              Forecast volatility (5 days)
            </div>
            <div className="text-2xl font-semibold text-[var(--color-text-primary)]">
              {formatVol(risk.predictedVol)}
            </div>
            <div className="text-xs text-[var(--color-text-muted)]">annualized</div>
          </div>
          <div>
            <div className="text-xs text-[var(--color-text-secondary)]">
              1-day Value at Risk (95%)
            </div>
            <div className="text-2xl font-semibold text-[var(--color-loss)]">
              {formatPrice(risk.valueAtRisk95)}
            </div>
            <div className="text-xs text-[var(--color-text-muted)]">
              a loss this large or larger on about 1 day in 20
            </div>
          </div>
        </div>

        <p className="mt-3 text-xs text-[var(--color-text-muted)]">
          {CORRELATION_NOTE[risk.correlationSource]}
          {uncovered > 0.005 && ` ${formatPrice(uncovered)} of holdings has no forecast yet.`}
        </p>

        <div className="mt-4 border-t border-[var(--color-border)] pt-4">
          <div className="mb-2 text-xs font-medium text-[var(--color-text-secondary)]">
            Holdings ranked by forecast risk
          </div>
          <ul className="flex flex-col gap-2">
            {ranked.map((h) => (
              <li key={h.symbol}>
                <Link
                  href={`/stocks/${h.symbol}`}
                  className="flex items-center justify-between gap-3 rounded-md px-2 py-1.5 text-sm transition-colors hover:bg-[var(--color-sidebar-hover)]"
                >
                  <span className="flex items-center gap-2">
                    <span className="font-medium text-[var(--color-text-primary)]">{h.symbol}</span>
                    <span className="text-xs text-[var(--color-text-muted)]">
                      {(h.weight * 100).toFixed(0)}% of portfolio
                    </span>
                  </span>
                  <span className="flex items-center gap-3">
                    <span className="text-[var(--color-text-secondary)]">
                      {formatVol(h.forecast?.predictedVol)}
                    </span>
                    {h.forecast && <RiskBadge regime={h.forecast.regime} />}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </div>
      </div>
    </section>
  )
}

'use client'

import Link from 'next/link'
import { useMemo } from 'react'
import { useRiskForecast, useRiskHistory } from '@/hooks/useRisk'
import IndicatorPanel from '@/components/stocks/IndicatorPanel'
import RiskBadge from './RiskBadge'
import { formatProb, formatVol, versusTypical } from '@/lib/utils/risk'
import type { RiskForecast } from '@/types/risk'

function ProbabilityBar({ forecast }: { forecast: RiskForecast }) {
  const parts = [
    { key: 'Low', p: forecast.probLow, color: 'var(--color-profit)' },
    { key: 'Normal', p: forecast.probNormal, color: 'var(--color-text-muted)' },
    { key: 'High', p: forecast.probHigh, color: 'var(--color-loss)' },
  ]
  return (
    <div>
      <div className="flex h-2.5 w-full overflow-hidden rounded-full bg-[var(--color-sidebar-hover)]">
        {parts.map((part) => (
          <div key={part.key} style={{ width: `${part.p * 100}%`, backgroundColor: part.color }} />
        ))}
      </div>
      <div className="mt-1.5 flex justify-between text-xs text-[var(--color-text-secondary)]">
        {parts.map((part) => (
          <span key={part.key}>
            {part.key} {formatProb(part.p)}
          </span>
        ))}
      </div>
    </div>
  )
}

function Drivers({ forecast }: { forecast: RiskForecast }) {
  const max = Math.max(...forecast.drivers.map((d) => Math.abs(d.impact)), 1e-9)
  return (
    <ul className="flex flex-col gap-2">
      {forecast.drivers.map((d) => {
        const up = d.impact > 0
        return (
          <li key={d.feature} className="text-xs">
            <div className="mb-1 flex justify-between gap-2">
              <span className="text-[var(--color-text-primary)]">{d.label}</span>
              <span className={up ? 'text-[var(--color-loss)]' : 'text-[var(--color-profit)]'}>
                {up ? '▲ raises risk' : '▼ lowers risk'}
              </span>
            </div>
            <div className="h-1.5 w-full rounded-full bg-[var(--color-sidebar-hover)]">
              <div
                className="h-1.5 rounded-full"
                style={{
                  width: `${(Math.abs(d.impact) / max) * 100}%`,
                  backgroundColor: up ? 'var(--color-loss)' : 'var(--color-profit)',
                }}
              />
            </div>
          </li>
        )
      })}
    </ul>
  )
}

/** The ML 5-day volatility forecast for one stock. Renders nothing when ML is off or no forecast exists. */
export default function RiskForecastCard({ symbol }: { symbol: string }) {
  const { data: forecast } = useRiskForecast(symbol)
  const { data: history } = useRiskHistory(symbol)

  const series = useMemo(() => {
    if (!history || history.length < 2) return null
    const predicted = history.map((h) => ({ time: h.asOf, value: h.predictedVol * 100 }))
    const realized = history
      .filter((h) => h.realizedVol !== null)
      .map((h) => ({ time: h.asOf, value: (h.realizedVol as number) * 100 }))
    return [
      { data: predicted, color: '#2563EB' },
      ...(realized.length ? [{ data: realized, color: '#94A3B8' }] : []),
    ]
  }, [history])

  if (!forecast) return null

  return (
    <section className="rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-5">
      <div className="mb-4 flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold text-[var(--color-text-primary)]">
            AI risk forecast · next {forecast.horizonDays} trading days
          </h2>
          <p className="text-xs text-[var(--color-text-muted)]">
            As of {forecast.asOf} close ·{' '}
            <Link href="/model" className="text-[var(--color-accent-blue)] hover:underline">
              how this model is evaluated
            </Link>
          </p>
        </div>
        <RiskBadge regime={forecast.regime} size="md" />
      </div>

      <div className="grid grid-cols-1 gap-6 md:grid-cols-3">
        <div>
          <div className="text-xs text-[var(--color-text-secondary)]">Forecast volatility</div>
          <div className="text-2xl font-semibold text-[var(--color-text-primary)]">
            {formatVol(forecast.predictedVol)}
          </div>
          <div className="text-xs text-[var(--color-text-secondary)]">
            annualized · {versusTypical(forecast.predictedVol, forecast.typicalVol)} (
            {formatVol(forecast.typicalVol)})
          </div>
          <div className="mt-1 text-xs text-[var(--color-text-muted)]">
            Past month: {formatVol(forecast.recentVol)}
          </div>
        </div>

        <div>
          <div className="mb-2 text-xs text-[var(--color-text-secondary)]">Regime probability</div>
          <ProbabilityBar forecast={forecast} />
        </div>

        <div>
          <div className="mb-2 text-xs text-[var(--color-text-secondary)]">Top drivers</div>
          <Drivers forecast={forecast} />
        </div>
      </div>

      {series && (
        <div className="mt-5">
          <IndicatorPanel
            title="Forecast (blue) vs realized (grey) 5-day volatility, %"
            series={series}
          />
        </div>
      )}
    </section>
  )
}

'use client'

import { useRiskForecast } from '@/hooks/useRisk'
import { formatVol } from '@/lib/utils/risk'
import RiskBadge from './RiskBadge'

/** Header badge: the stock's forecast risk regime and 5-day volatility. Hidden without a forecast. */
export default function StockRiskBadge({ symbol }: { symbol: string }) {
  const { data: forecast } = useRiskForecast(symbol)
  if (!forecast) return null
  return (
    <span
      className="inline-flex items-center gap-2"
      title={`AI forecast of the next ${forecast.horizonDays} trading days, as of ${forecast.asOf}`}
    >
      <RiskBadge regime={forecast.regime} />
      <span className="text-xs text-[var(--color-text-secondary)]">
        5-day vol {formatVol(forecast.predictedVol, 0)}
      </span>
    </span>
  )
}

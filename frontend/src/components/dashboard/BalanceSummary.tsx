'use client'

import AnimatedNumber from '@/components/ui/AnimatedNumber'
import { formatPrice, formatChangePercent } from '@/lib/utils/format'

const formatSignedPrice = (value: number) => `${value >= 0 ? '+' : ''}${formatPrice(value)}`

export function SummaryTile({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-1 rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-4 transition-shadow hover:shadow-md">
      <span className="text-xs font-medium text-[var(--color-text-secondary)]">{label}</span>
      <span className="text-xl font-semibold tabular-nums text-[var(--color-text-primary)]">
        {value}
      </span>
    </div>
  )
}

export default function BalanceSummary({
  cashBalance,
  netWorth,
  dayChangeValue,
  dayChangePercent,
}: {
  cashBalance: number
  netWorth: number
  dayChangeValue: number
  dayChangePercent: number
}) {
  const isPositive = dayChangeValue >= 0
  const changeColor = isPositive ? 'var(--color-profit)' : 'var(--color-loss)'

  return (
    <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 sm:gap-4">
      <SummaryTile
        label="Cash balance"
        value={<AnimatedNumber value={cashBalance} format={formatPrice} />}
      />
      <SummaryTile
        label="Total net worth"
        value={<AnimatedNumber value={netWorth} format={formatPrice} />}
      />
      <div className="col-span-2 flex flex-col gap-1 rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-4 transition-shadow hover:shadow-md sm:col-span-1">
        <span className="text-xs font-medium text-[var(--color-text-secondary)]">Day change</span>
        <span className="text-xl font-semibold tabular-nums" style={{ color: changeColor }}>
          <AnimatedNumber value={dayChangeValue} format={formatSignedPrice} /> (
          {formatChangePercent(dayChangePercent)})
        </span>
      </div>
    </div>
  )
}

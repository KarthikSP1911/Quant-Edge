import type { RiskRegime } from '@/types/risk'
import { REGIME_STYLE } from '@/lib/utils/risk'

export default function RiskBadge({
  regime,
  size = 'sm',
}: {
  regime: RiskRegime
  size?: 'sm' | 'md'
}) {
  const style = REGIME_STYLE[regime]
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full font-medium whitespace-nowrap ${
        size === 'md' ? 'px-3 py-1 text-sm' : 'px-2 py-0.5 text-xs'
      }`}
      style={{ color: style.color, backgroundColor: style.bg }}
    >
      <span className="h-1.5 w-1.5 rounded-full" style={{ backgroundColor: style.color }} />
      {style.label}
    </span>
  )
}

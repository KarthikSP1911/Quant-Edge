import type { RiskRegime } from '@/types/risk'

/** 0.2534 -> "25.3%" */
export function formatVol(vol: number | null | undefined, digits = 1): string {
  if (vol === null || vol === undefined || Number.isNaN(vol)) return '—'
  return `${(vol * 100).toFixed(digits)}%`
}

export function formatProb(p: number): string {
  return `${Math.round(p * 100)}%`
}

export const REGIME_STYLE: Record<RiskRegime, { label: string; color: string; bg: string }> = {
  LOW: { label: 'Low risk', color: 'var(--color-profit)', bg: 'rgba(22, 163, 74, 0.10)' },
  NORMAL: {
    label: 'Normal risk',
    color: 'var(--color-text-secondary)',
    bg: 'var(--color-sidebar-hover)',
  },
  HIGH: { label: 'High risk', color: 'var(--color-loss)', bg: 'rgba(220, 38, 38, 0.10)' },
}

/** How the forecast compares with the stock's own typical weekly volatility, e.g. "1.9× normal". */
export function versusTypical(predicted: number, typical: number): string {
  if (!typical) return ''
  const ratio = predicted / typical
  return `${ratio.toFixed(1)}× its usual`
}

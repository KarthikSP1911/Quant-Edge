import type { AlertConditionType, AlertFiredEvent } from '@/types/alert'
import { formatPrice } from './format'

interface ConditionMeta {
  label: string
  group: 'Price' | 'Daily move' | 'RSI (14)'
  thresholdLabel: string
  /** Bounds the backend enforces (AlertService.validateThreshold). */
  min: number
  max?: number
  step: number
  describe: (threshold: number) => string
}

export const CONDITIONS: Record<AlertConditionType, ConditionMeta> = {
  PRICE_ABOVE: {
    label: 'Price above',
    group: 'Price',
    thresholdLabel: 'Price (USD)',
    min: 0.01,
    step: 0.01,
    describe: (t) => `Price above ${formatPrice(t)}`,
  },
  PRICE_BELOW: {
    label: 'Price below',
    group: 'Price',
    thresholdLabel: 'Price (USD)',
    min: 0.01,
    step: 0.01,
    describe: (t) => `Price below ${formatPrice(t)}`,
  },
  PCT_CHANGE_UP: {
    label: 'Up % on the day',
    group: 'Daily move',
    thresholdLabel: 'Move (%)',
    min: 0.1,
    max: 50,
    step: 0.1,
    describe: (t) => `Up ${t}% or more vs previous close`,
  },
  PCT_CHANGE_DOWN: {
    label: 'Down % on the day',
    group: 'Daily move',
    thresholdLabel: 'Move (%)',
    min: 0.1,
    max: 50,
    step: 0.1,
    describe: (t) => `Down ${t}% or more vs previous close`,
  },
  RSI_CROSS_ABOVE: {
    label: 'RSI crosses above',
    group: 'RSI (14)',
    thresholdLabel: 'RSI level',
    min: 1,
    max: 99,
    step: 1,
    describe: (t) => `RSI(14) crosses above ${t}`,
  },
  RSI_CROSS_BELOW: {
    label: 'RSI crosses below',
    group: 'RSI (14)',
    thresholdLabel: 'RSI level',
    min: 1,
    max: 99,
    step: 1,
    describe: (t) => `RSI(14) crosses below ${t}`,
  },
}

export const CONDITION_TYPES = Object.keys(CONDITIONS) as AlertConditionType[]

/** A sensible starting threshold when the user picks a condition type. */
export function defaultThreshold(type: AlertConditionType, price?: number): number {
  switch (type) {
    case 'PRICE_ABOVE':
      return price ? Math.round(price * 1.05 * 100) / 100 : 100
    case 'PRICE_BELOW':
      return price ? Math.round(price * 0.95 * 100) / 100 : 100
    case 'PCT_CHANGE_UP':
    case 'PCT_CHANGE_DOWN':
      return 3
    case 'RSI_CROSS_ABOVE':
      return 70
    case 'RSI_CROSS_BELOW':
      return 30
  }
}

/** Client-side mirror of the backend range check; null when valid. */
export function thresholdError(type: AlertConditionType, value: number): string | null {
  const meta = CONDITIONS[type]
  if (!Number.isFinite(value)) return 'Enter a number.'
  if (value < meta.min || (meta.max !== undefined && value > meta.max)) {
    return meta.max !== undefined
      ? `Must be between ${meta.min} and ${meta.max}.`
      : `Must be at least ${meta.min}.`
  }
  return null
}

export const COOLDOWN_OPTIONS = [
  { seconds: 300, label: '5 minutes' },
  { seconds: 900, label: '15 minutes' },
  { seconds: 3600, label: '1 hour' },
  { seconds: 14400, label: '4 hours' },
  { seconds: 86400, label: '1 day' },
]

export function formatCooldown(seconds: number): string {
  if (seconds % 86400 === 0) return `${seconds / 86400}d`
  if (seconds % 3600 === 0) return `${seconds / 3600}h`
  if (seconds % 60 === 0) return `${seconds / 60}m`
  return `${seconds}s`
}

/** One-line toast text for an `alert-fired` SSE event. */
export function describeFired(event: AlertFiredEvent): string {
  const observed = event.observedValue
  switch (event.conditionType) {
    case 'PCT_CHANGE_UP':
    case 'PCT_CHANGE_DOWN':
      return observed == null
        ? `${event.symbol} at ${formatPrice(event.price)}`
        : `${event.symbol} ${observed > 0 ? '+' : ''}${observed.toFixed(2)}% today, at ${formatPrice(event.price)}`
    case 'RSI_CROSS_ABOVE':
    case 'RSI_CROSS_BELOW':
      return `${event.symbol} RSI(14) is ${observed?.toFixed(1) ?? '—'}, price ${formatPrice(event.price)}`
    default:
      return `${event.symbol} is at ${formatPrice(event.price)}`
  }
}

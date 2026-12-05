import type { BacktestStrategy, StrategySpec, StrategyType } from '@/types/backtest'

interface ParamMeta {
  key: string
  label: string
  min: number
  max: number
  step: number
  default: number
}

interface StrategyMeta {
  label: string
  summary: string
  params: ParamMeta[]
}

/** Bounds match the backend (StrategySpec.java) and the ML service (ml/app/main.py). */
export const STRATEGIES: Record<StrategyType, StrategyMeta> = {
  SMA_CROSS: {
    label: 'Moving-average crossover',
    summary: 'Long while the fast SMA of closes is above the slow SMA, flat otherwise.',
    params: [
      { key: 'fast', label: 'Fast SMA (days)', min: 2, max: 200, step: 1, default: 20 },
      { key: 'slow', label: 'Slow SMA (days)', min: 3, max: 400, step: 1, default: 50 },
    ],
  },
  RSI_BAND: {
    label: 'RSI mean reversion',
    summary: 'Buy when RSI drops below the lower band, sell when it rises above the upper band.',
    params: [
      { key: 'period', label: 'RSI period', min: 2, max: 50, step: 1, default: 14 },
      { key: 'buyBelow', label: 'Buy below', min: 1, max: 99, step: 1, default: 30 },
      { key: 'sellAbove', label: 'Sell above', min: 1, max: 99, step: 1, default: 70 },
    ],
  },
  BREAKOUT: {
    label: 'Donchian breakout',
    summary:
      'Buy on a close above the prior N-day high, sell on a close below the prior M-day low.',
    params: [
      { key: 'lookback', label: 'Entry lookback (days)', min: 5, max: 252, step: 1, default: 20 },
      {
        key: 'exitLookback',
        label: 'Exit lookback (days)',
        min: 2,
        max: 252,
        step: 1,
        default: 10,
      },
    ],
  },
  BUY_AND_HOLD: {
    label: 'Buy and hold',
    summary: 'Buy at the first open and hold to the end: the baseline every strategy should beat.',
    params: [],
  },
}

export const STRATEGY_TYPES = Object.keys(STRATEGIES) as StrategyType[]

export function defaultParams(type: StrategyType): Record<string, number> {
  return Object.fromEntries(STRATEGIES[type].params.map((p) => [p.key, p.default]))
}

export function toSpec(type: StrategyType, params: Record<string, number>): StrategySpec {
  switch (type) {
    case 'SMA_CROSS':
      return { type, fast: params.fast, slow: params.slow }
    case 'RSI_BAND':
      return { type, period: params.period, buyBelow: params.buyBelow, sellAbove: params.sellAbove }
    case 'BREAKOUT':
      return { type, lookback: params.lookback, exitLookback: params.exitLookback }
    case 'BUY_AND_HOLD':
      return { type }
  }
}

/** Client-side mirror of the server's rules; null when valid. */
export function paramsError(type: StrategyType, params: Record<string, number>): string | null {
  for (const p of STRATEGIES[type].params) {
    const v = params[p.key]
    if (!Number.isFinite(v) || v < p.min || v > p.max) {
      return `${p.label} must be between ${p.min} and ${p.max}.`
    }
  }
  if (type === 'SMA_CROSS' && params.fast >= params.slow) {
    return 'The fast SMA must be shorter than the slow one.'
  }
  if (type === 'RSI_BAND' && params.buyBelow >= params.sellAbove) {
    return 'The buy band must be below the sell band.'
  }
  return null
}

export function describeStrategy(s: BacktestStrategy): string {
  switch (s.type) {
    case 'SMA_CROSS':
      return `SMA ${s.fast}/${s.slow} crossover`
    case 'RSI_BAND':
      return `RSI(${s.period}) buy < ${s.buyBelow}, sell > ${s.sellAbove}`
    case 'BREAKOUT':
      return `Breakout ${s.lookback}d high / ${s.exitLookback}d low`
    case 'BUY_AND_HOLD':
      return 'Buy and hold'
  }
}

export function formatPct(value: number | null | undefined, digits = 1): string {
  if (value === null || value === undefined) return '—'
  const pct = value * 100
  return `${pct > 0 ? '+' : ''}${pct.toFixed(digits)}%`
}

export function formatRatio(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : value.toFixed(2)
}

/** Today's date in New York (the market's calendar), as YYYY-MM-DD. */
export function marketToday(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/New_York' }).format(new Date())
}

export function yearsBefore(isoDate: string, years: number): string {
  const d = new Date(`${isoDate}T00:00:00Z`)
  d.setUTCFullYear(d.getUTCFullYear() - years)
  return d.toISOString().slice(0, 10)
}

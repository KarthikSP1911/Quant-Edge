'use client'

import { useState } from 'react'
import { useCompanies } from '@/hooks/useCompanies'
import {
  STRATEGIES,
  STRATEGY_TYPES,
  defaultParams,
  marketToday,
  paramsError,
  toSpec,
  yearsBefore,
} from '@/lib/utils/backtest'
import type { RunBacktestInput, StrategyType } from '@/types/backtest'

const fieldClass =
  'w-full rounded-md border border-[var(--color-border)] bg-[var(--color-card-bg)] px-3 py-2 text-sm text-[var(--color-text-primary)] focus:border-[var(--color-accent-blue)] focus:outline-none'
const labelClass = 'flex flex-col gap-1.5 text-sm font-medium text-[var(--color-text-primary)]'

interface StrategyFormProps {
  initialSymbol?: string
  running: boolean
  onRun: (input: RunBacktestInput) => void
}

export default function StrategyForm({ initialSymbol, running, onRun }: StrategyFormProps) {
  const { data: companies } = useCompanies()
  const today = marketToday()
  const [symbol, setSymbol] = useState(initialSymbol ?? 'AAPL')
  const [type, setType] = useState<StrategyType>('SMA_CROSS')
  const [params, setParams] = useState<Record<string, number>>(defaultParams('SMA_CROSS'))
  const [startDate, setStartDate] = useState(yearsBefore(today, 3))
  const [endDate, setEndDate] = useState(today)
  const [capital, setCapital] = useState(10_000)
  const [commissionBps, setCommissionBps] = useState(0)
  const [slippageBps, setSlippageBps] = useState(5)

  const strategyError = paramsError(type, params)
  const dateError =
    startDate >= endDate
      ? 'The start date must be before the end date.'
      : endDate > today
        ? "The end date can't be in the future."
        : startDate < yearsBefore(endDate, 10)
          ? 'The window can be at most 10 years.'
          : null
  const error = strategyError ?? dateError

  const changeType = (next: StrategyType) => {
    setType(next)
    setParams(defaultParams(next))
  }

  const submit = (e: React.FormEvent) => {
    e.preventDefault()
    if (error || running) return
    onRun({
      symbol,
      strategy: toSpec(type, params),
      startDate,
      endDate,
      initialCapital: capital,
      commissionBps,
      slippageBps,
    })
  }

  return (
    <form
      onSubmit={submit}
      className="flex flex-col gap-4 rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-4"
    >
      <label className={labelClass}>
        Stock
        <select value={symbol} onChange={(e) => setSymbol(e.target.value)} className={fieldClass}>
          {!companies && <option value={symbol}>{symbol}</option>}
          {companies?.map((c) => (
            <option key={c.symbol} value={c.symbol}>
              {c.symbol} · {c.name}
            </option>
          ))}
        </select>
      </label>

      <label className={labelClass}>
        Strategy
        <select
          value={type}
          onChange={(e) => changeType(e.target.value as StrategyType)}
          className={fieldClass}
        >
          {STRATEGY_TYPES.map((t) => (
            <option key={t} value={t}>
              {STRATEGIES[t].label}
            </option>
          ))}
        </select>
        <span className="text-xs font-normal text-[var(--color-text-secondary)]">
          {STRATEGIES[type].summary}
        </span>
      </label>

      {STRATEGIES[type].params.length > 0 && (
        <div className="grid grid-cols-2 gap-3">
          {STRATEGIES[type].params.map((p) => (
            <label key={p.key} className={labelClass}>
              {p.label}
              <input
                type="number"
                min={p.min}
                max={p.max}
                step={p.step}
                value={Number.isFinite(params[p.key]) ? params[p.key] : ''}
                onChange={(e) => setParams({ ...params, [p.key]: e.target.valueAsNumber })}
                className={fieldClass}
              />
            </label>
          ))}
        </div>
      )}

      <div className="grid grid-cols-2 gap-3">
        <label className={labelClass}>
          From
          <input
            type="date"
            value={startDate}
            max={endDate}
            onChange={(e) => setStartDate(e.target.value)}
            className={fieldClass}
          />
        </label>
        <label className={labelClass}>
          To
          <input
            type="date"
            value={endDate}
            max={today}
            onChange={(e) => setEndDate(e.target.value)}
            className={fieldClass}
          />
        </label>
      </div>

      <details className="text-sm">
        <summary className="cursor-pointer font-medium text-[var(--color-text-secondary)]">
          Capital and costs
        </summary>
        <div className="mt-3 grid grid-cols-3 gap-3">
          <label className={labelClass}>
            Capital ($)
            <input
              type="number"
              min={100}
              step={100}
              value={capital}
              onChange={(e) => setCapital(e.target.valueAsNumber)}
              className={fieldClass}
            />
          </label>
          <label className={labelClass}>
            Commission (bps)
            <input
              type="number"
              min={0}
              max={100}
              step={1}
              value={commissionBps}
              onChange={(e) => setCommissionBps(e.target.valueAsNumber)}
              className={fieldClass}
            />
          </label>
          <label className={labelClass}>
            Slippage (bps)
            <input
              type="number"
              min={0}
              max={100}
              step={1}
              value={slippageBps}
              onChange={(e) => setSlippageBps(e.target.valueAsNumber)}
              className={fieldClass}
            />
          </label>
        </div>
      </details>

      {error && <p className="text-xs text-[var(--color-loss)]">{error}</p>}

      <button
        type="submit"
        disabled={!!error || running}
        className="rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
      >
        {running ? 'Running…' : 'Run backtest'}
      </button>
    </form>
  )
}

'use client'

import { useEffect, useState } from 'react'
import { toast } from 'sonner'
import { useCompanies } from '@/hooks/useCompanies'
import { useCreateAlert } from '@/hooks/useAlerts'
import {
  CONDITIONS,
  CONDITION_TYPES,
  COOLDOWN_OPTIONS,
  defaultThreshold,
  thresholdError,
} from '@/lib/utils/alerts'
import type { AlertConditionType } from '@/types/alert'

interface CreateAlertDialogProps {
  onClose: () => void
  /** Prefills and locks the symbol (used from a stock's page). */
  symbol?: string
  /** Current price, used to suggest a price threshold 5% away. */
  price?: number
}

const fieldClass =
  'w-full rounded-md border border-[var(--color-border)] bg-white px-3 py-2 text-sm text-[var(--color-text-primary)] focus:border-[var(--color-accent-blue)] focus:outline-none disabled:bg-[var(--color-sidebar-hover)]'

export default function CreateAlertDialog({ onClose, symbol, price }: CreateAlertDialogProps) {
  const { data: companies } = useCompanies()
  const createAlert = useCreateAlert()
  const [selectedSymbol, setSelectedSymbol] = useState(symbol ?? '')
  const [conditionType, setConditionType] = useState<AlertConditionType>('PRICE_ABOVE')
  const [threshold, setThreshold] = useState(String(defaultThreshold('PRICE_ABOVE', price)))
  const [cooldownSeconds, setCooldownSeconds] = useState(3600)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  const meta = CONDITIONS[conditionType]
  const value = Number(threshold)
  const error = threshold === '' ? null : thresholdError(conditionType, value)
  const canSubmit = !!selectedSymbol && threshold !== '' && !error && !createAlert.isPending

  const changeType = (type: AlertConditionType) => {
    setConditionType(type)
    setThreshold(String(defaultThreshold(type, price)))
  }

  const submit = (e: React.FormEvent) => {
    e.preventDefault()
    if (!canSubmit) return
    createAlert.mutate(
      { symbol: selectedSymbol, conditionType, threshold: value, cooldownSeconds },
      {
        onSuccess: () => {
          toast.success(`Alert set: ${selectedSymbol} · ${meta.describe(value)}`)
          onClose()
        },
        onError: (err) => toast.error(err instanceof Error ? err.message : 'Could not save alert.'),
      },
    )
  }

  const groups = Array.from(new Set(CONDITION_TYPES.map((t) => CONDITIONS[t].group)))

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-labelledby="create-alert-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <form
        onSubmit={submit}
        className="flex w-full max-w-md flex-col overflow-hidden rounded-xl border border-[var(--color-border)] bg-white shadow-2xl"
      >
        <div className="flex items-center justify-between border-b border-[var(--color-border)] p-4">
          <h2
            id="create-alert-title"
            className="text-lg font-semibold text-[var(--color-text-primary)]"
          >
            New alert
          </h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-md text-[var(--color-text-secondary)] transition-colors hover:bg-[var(--color-sidebar-hover)] hover:text-[var(--color-text-primary)]"
          >
            ✕
          </button>
        </div>

        <div className="flex flex-col gap-4 p-4">
          <label className="flex flex-col gap-1.5 text-sm font-medium text-[var(--color-text-primary)]">
            Stock
            <select
              value={selectedSymbol}
              onChange={(e) => setSelectedSymbol(e.target.value)}
              disabled={!!symbol}
              className={fieldClass}
              required
            >
              {!symbol && <option value="">Choose a stock…</option>}
              {symbol && <option value={symbol}>{symbol}</option>}
              {!symbol &&
                companies?.map((c) => (
                  <option key={c.symbol} value={c.symbol}>
                    {c.symbol} · {c.name}
                  </option>
                ))}
            </select>
          </label>

          <label className="flex flex-col gap-1.5 text-sm font-medium text-[var(--color-text-primary)]">
            Condition
            <select
              value={conditionType}
              onChange={(e) => changeType(e.target.value as AlertConditionType)}
              className={fieldClass}
            >
              {groups.map((group) => (
                <optgroup key={group} label={group}>
                  {CONDITION_TYPES.filter((t) => CONDITIONS[t].group === group).map((t) => (
                    <option key={t} value={t}>
                      {CONDITIONS[t].label}
                    </option>
                  ))}
                </optgroup>
              ))}
            </select>
          </label>

          <label className="flex flex-col gap-1.5 text-sm font-medium text-[var(--color-text-primary)]">
            {meta.thresholdLabel}
            <input
              type="number"
              inputMode="decimal"
              value={threshold}
              min={meta.min}
              max={meta.max}
              step={meta.step}
              onChange={(e) => setThreshold(e.target.value)}
              aria-invalid={!!error}
              aria-describedby="alert-threshold-help"
              className={fieldClass}
              required
            />
            <span
              id="alert-threshold-help"
              className={`text-xs font-normal ${error ? 'text-[var(--color-loss)]' : 'text-[var(--color-text-secondary)]'}`}
            >
              {error ?? (value ? meta.describe(value) : ' ')}
            </span>
          </label>

          <label className="flex flex-col gap-1.5 text-sm font-medium text-[var(--color-text-primary)]">
            Don&apos;t repeat for
            <select
              value={cooldownSeconds}
              onChange={(e) => setCooldownSeconds(Number(e.target.value))}
              className={fieldClass}
            >
              {COOLDOWN_OPTIONS.map((o) => (
                <option key={o.seconds} value={o.seconds}>
                  {o.label}
                </option>
              ))}
            </select>
          </label>

          <p className="text-xs text-[var(--color-text-muted)]">
            Alerts are checked on every price sync. RSI alerts fire only when RSI crosses the level,
            not while it stays past it.
          </p>
        </div>

        <div className="flex justify-end gap-2 border-t border-[var(--color-border)] p-4">
          <button
            type="button"
            onClick={onClose}
            className="rounded-md border border-[var(--color-border)] px-4 py-2 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={!canSubmit}
            className="rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {createAlert.isPending ? 'Saving…' : 'Create alert'}
          </button>
        </div>
      </form>
    </div>
  )
}

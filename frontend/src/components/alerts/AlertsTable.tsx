'use client'

import Link from 'next/link'
import { useState } from 'react'
import { CONDITIONS, formatCooldown } from '@/lib/utils/alerts'
import type { Alert, AlertStatus } from '@/types/alert'

const STATUS_STYLES: Record<AlertStatus, string> = {
  ACTIVE: 'bg-green-50 text-[var(--color-profit)]',
  PAUSED: 'bg-amber-50 text-[var(--color-warning)]',
  CANCELLED: 'bg-[var(--color-sidebar-hover)] text-[var(--color-text-muted)]',
}

function formatDateTime(iso: string | null): string {
  if (!iso) return 'Never'
  return new Date(iso).toLocaleString('en-US', {
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  })
}

interface AlertsTableProps {
  alerts: Alert[]
  onToggle: (alert: Alert) => void
  onDelete: (alert: Alert) => void
}

export default function AlertsTable({ alerts, onToggle, onDelete }: AlertsTableProps) {
  const [confirmingId, setConfirmingId] = useState<string | null>(null)

  return (
    <div className="overflow-x-auto rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)]">
      <table className="w-full text-sm">
        <thead>
          <tr className="border-b border-[var(--color-border)] text-left text-xs font-medium tracking-wide text-[var(--color-text-secondary)] uppercase">
            <th className="px-4 py-3">Stock</th>
            <th className="px-4 py-3">Condition</th>
            <th className="px-4 py-3">Status</th>
            <th className="px-4 py-3">Cooldown</th>
            <th className="px-4 py-3">Last fired</th>
            <th className="px-4 py-3 text-right">
              <span className="sr-only">Actions</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {alerts.map((alert) => (
            <tr
              key={alert.id}
              className="border-b border-[var(--color-border)] last:border-b-0 hover:bg-[var(--color-page-bg)]"
            >
              <td className="px-4 py-3">
                <Link
                  href={`/stocks/${alert.company.symbol}`}
                  className="font-medium text-[var(--color-text-primary)] hover:text-[var(--color-accent-blue)]"
                >
                  {alert.company.symbol}
                </Link>
                <p className="text-xs text-[var(--color-text-secondary)]">{alert.company.name}</p>
              </td>
              <td className="px-4 py-3 text-[var(--color-text-primary)]">
                {CONDITIONS[alert.conditionType]?.describe(alert.threshold) ?? alert.conditionType}
              </td>
              <td className="px-4 py-3">
                <span
                  className={`rounded-full px-2 py-0.5 text-xs font-medium ${STATUS_STYLES[alert.status]}`}
                >
                  {alert.status.charAt(0) + alert.status.slice(1).toLowerCase()}
                </span>
              </td>
              <td className="px-4 py-3 text-[var(--color-text-secondary)]">
                {formatCooldown(alert.cooldownSeconds)}
              </td>
              <td className="px-4 py-3 text-[var(--color-text-secondary)]">
                {formatDateTime(alert.lastFiredAt)}
              </td>
              <td className="px-4 py-3">
                <div className="flex justify-end gap-2">
                  {confirmingId === alert.id ? (
                    <>
                      <button
                        type="button"
                        onClick={() => {
                          setConfirmingId(null)
                          onDelete(alert)
                        }}
                        className="rounded-md bg-[var(--color-loss)] px-3 py-1 text-xs font-medium text-white hover:opacity-90"
                      >
                        Delete
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmingId(null)}
                        className="rounded-md border border-[var(--color-border)] px-3 py-1 text-xs font-medium text-[var(--color-text-primary)] hover:bg-[var(--color-sidebar-hover)]"
                      >
                        Keep
                      </button>
                    </>
                  ) : (
                    <>
                      {alert.status !== 'CANCELLED' && (
                        <button
                          type="button"
                          onClick={() => onToggle(alert)}
                          className="rounded-md border border-[var(--color-border)] px-3 py-1 text-xs font-medium text-[var(--color-text-primary)] hover:bg-[var(--color-sidebar-hover)]"
                        >
                          {alert.status === 'ACTIVE' ? 'Pause' : 'Resume'}
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => setConfirmingId(alert.id)}
                        aria-label={`Delete ${alert.company.symbol} alert`}
                        className="rounded-md border border-[var(--color-border)] px-3 py-1 text-xs font-medium text-[var(--color-loss)] hover:bg-red-50"
                      >
                        Delete
                      </button>
                    </>
                  )}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

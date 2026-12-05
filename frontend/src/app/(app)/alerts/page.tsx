'use client'

import { useState } from 'react'
import { toast } from 'sonner'
import { useAlerts, useDeleteAlert, useUpdateAlert } from '@/hooks/useAlerts'
import AlertsTable from '@/components/alerts/AlertsTable'
import CreateAlertDialog from '@/components/alerts/CreateAlertDialog'
import { WatchlistTableSkeleton } from '@/components/watchlist/WatchlistStates'
import type { Alert } from '@/types/alert'

export default function AlertsPage() {
  const { data: alerts, isPending, isError, refetch } = useAlerts()
  const updateAlert = useUpdateAlert()
  const deleteAlert = useDeleteAlert()
  const [creating, setCreating] = useState(false)

  const toggle = (alert: Alert) => {
    const status = alert.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE'
    updateAlert.mutate(
      { id: alert.id, input: { status } },
      {
        onError: (err) =>
          toast.error(err instanceof Error ? err.message : 'Could not update the alert.'),
      },
    )
  }

  const remove = (alert: Alert) => {
    deleteAlert.mutate(alert.id, {
      onSuccess: () => toast.success(`Deleted the ${alert.company.symbol} alert`),
      onError: (err) =>
        toast.error(err instanceof Error ? err.message : 'Could not delete the alert.'),
    })
  }

  const activeCount = alerts?.filter((a) => a.status === 'ACTIVE').length ?? 0

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold text-[var(--color-text-primary)]">Alerts</h1>
          <p className="text-sm text-[var(--color-text-secondary)]">
            Get notified when a price, daily move or RSI level is hit.
            {alerts && alerts.length > 0 && ` ${activeCount} active.`}
          </p>
        </div>
        <button
          type="button"
          onClick={() => setCreating(true)}
          className="rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700"
        >
          New alert
        </button>
      </div>

      {isPending && <WatchlistTableSkeleton />}

      {isError && (
        <div className="flex flex-col items-center gap-3 rounded-lg border border-dashed border-[var(--color-loss)]/40 bg-red-50/40 py-16 text-center">
          <p className="font-medium text-[var(--color-text-primary)]">
            Couldn&apos;t load your alerts
          </p>
          <button
            type="button"
            onClick={() => refetch()}
            className="rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700"
          >
            Retry
          </button>
        </div>
      )}

      {!isPending && !isError && alerts?.length === 0 && (
        <div className="flex flex-col items-center gap-2 rounded-lg border border-dashed border-[var(--color-border)] py-16 text-center">
          <p className="font-medium text-[var(--color-text-primary)]">No alerts yet</p>
          <p className="max-w-sm text-sm text-[var(--color-text-secondary)]">
            Set one here or from any stock page, for example &ldquo;AAPL down 3% on the day&rdquo;
            or &ldquo;RSI crosses below 30&rdquo;.
          </p>
          <button
            type="button"
            onClick={() => setCreating(true)}
            className="mt-2 rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-blue-700"
          >
            Create your first alert
          </button>
        </div>
      )}

      {!isPending && !isError && alerts && alerts.length > 0 && (
        <AlertsTable alerts={alerts} onToggle={toggle} onDelete={remove} />
      )}

      {creating && <CreateAlertDialog onClose={() => setCreating(false)} />}
    </div>
  )
}

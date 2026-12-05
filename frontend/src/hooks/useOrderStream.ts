'use client'

import { useEffect } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { connectOrderStream } from '@/lib/sse/orderStream'
import { getAccessToken } from '@/lib/auth/tokens'
import { formatPrice } from '@/lib/utils/format'
import type { OrderFillEvent } from '@/types/order'
import type { RiskAlertEvent } from '@/types/risk'
import type { AlertFiredEvent } from '@/types/alert'
import { formatVol } from '@/lib/utils/risk'
import { CONDITIONS, describeFired } from '@/lib/utils/alerts'

const RECONNECT_DELAY_MS = 3000

/** Subscribes to the per-user SSE stream for as long as it's mounted: toasts order fills, ML
 * risk alerts and the user's own price/move/RSI alerts, and invalidates the caches they affect. Reconnects on drop with a fixed backoff. */
export function useOrderStream() {
  const queryClient = useQueryClient()

  useEffect(() => {
    let source: EventSource | null = null
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null
    let stopped = false

    const handleFill = (fill: OrderFillEvent) => {
      const verb = fill.side === 'BUY' ? 'Bought' : 'Sold'
      toast.success(`${verb} ${fill.quantity} ${fill.symbol} @ ${formatPrice(fill.price)}`)
      void queryClient.invalidateQueries({ queryKey: ['orders'] })
      void queryClient.invalidateQueries({ queryKey: ['portfolio'] })
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] })
    }

    const handleRiskAlert = (alert: RiskAlertEvent) => {
      toast.warning(`${alert.symbol} turned high-risk`, {
        description: `Forecast 5-day volatility ${formatVol(alert.predictedVol)} vs its usual ${formatVol(alert.typicalVol)}. You hold ${alert.quantity} shares.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['risk'] })
    }

    const handleAlertFired = (alert: AlertFiredEvent) => {
      toast.info(
        `Alert: ${CONDITIONS[alert.conditionType]?.describe(alert.threshold) ?? alert.symbol}`,
        {
          description: describeFired(alert),
        },
      )
      void queryClient.invalidateQueries({ queryKey: ['alerts'] })
    }

    const connect = () => {
      if (stopped || !getAccessToken()) return
      source = connectOrderStream(handleFill, handleRiskAlert, handleAlertFired)
      if (!source) return

      source.onerror = () => {
        source?.close()
        source = null
        if (!stopped) {
          reconnectTimer = setTimeout(connect, RECONNECT_DELAY_MS)
        }
      }
    }

    connect()

    return () => {
      stopped = true
      source?.close()
      if (reconnectTimer) clearTimeout(reconnectTimer)
    }
  }, [queryClient])
}

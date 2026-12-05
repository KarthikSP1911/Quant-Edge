import { API_BASE_URL } from '@/lib/config'
import { getAccessToken } from '@/lib/auth/tokens'
import type { AlertFiredEvent } from '@/types/alert'
import type { OrderFillEvent } from '@/types/order'
import type { RiskAlertEvent } from '@/types/risk'

/**
 * Opens the order-fill SSE connection. EventSource can't set an Authorization header, so the
 * access token is passed as a query param — the backend only honors that on this one path.
 * Returns null if there's no token to authenticate with yet.
 */
export function connectOrderStream(
  onFill: (event: OrderFillEvent) => void,
  onRiskAlert?: (event: RiskAlertEvent) => void,
  onAlertFired?: (event: AlertFiredEvent) => void,
): EventSource | null {
  const token = getAccessToken()
  if (!token) return null

  const source = new EventSource(
    `${API_BASE_URL}/api/orders/stream?token=${encodeURIComponent(token)}`,
  )

  source.addEventListener('order-fill', (event) => {
    const messageEvent = event as MessageEvent<string>
    onFill(JSON.parse(messageEvent.data) as OrderFillEvent)
  })

  // Sent by the nightly ML risk run to holders of a stock whose risk regime just turned HIGH.
  if (onRiskAlert) {
    source.addEventListener('risk-alert', (event) => {
      const messageEvent = event as MessageEvent<string>
      onRiskAlert(JSON.parse(messageEvent.data) as RiskAlertEvent)
    })
  }

  // Sent by AlertEvaluationService when one of the user's price/move/RSI alerts fires.
  if (onAlertFired) {
    source.addEventListener('alert-fired', (event) => {
      const messageEvent = event as MessageEvent<string>
      onAlertFired(JSON.parse(messageEvent.data) as AlertFiredEvent)
    })
  }

  return source
}

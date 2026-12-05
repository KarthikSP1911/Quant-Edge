// Mirrors the backend's `Alert` GraphQL type and the `alert-fired` SSE event
// (backend/src/main/resources/graphql/schema.graphqls, AlertEvaluationService.AlertFiredEvent).

export type AlertConditionType =
  | 'PRICE_ABOVE'
  | 'PRICE_BELOW'
  | 'PCT_CHANGE_UP'
  | 'PCT_CHANGE_DOWN'
  | 'RSI_CROSS_ABOVE'
  | 'RSI_CROSS_BELOW'

export type AlertStatus = 'ACTIVE' | 'PAUSED' | 'CANCELLED'

export interface Alert {
  id: string
  company: { symbol: string; name: string; logoUrl: string | null }
  conditionType: AlertConditionType
  /** A price, a percent move or an RSI level, depending on conditionType. */
  threshold: number
  status: AlertStatus
  cooldownSeconds: number
  lastFiredAt: string | null
  createdAt: string
}

export interface CreateAlertInput {
  symbol: string
  conditionType: AlertConditionType
  threshold: number
  cooldownSeconds?: number
}

export interface UpdateAlertInput {
  conditionType?: AlertConditionType
  threshold?: number
  cooldownSeconds?: number
  status?: AlertStatus
}

export interface AlertFiredEvent {
  alertId: string
  symbol: string
  conditionType: AlertConditionType
  threshold: number
  price: number
  /** What met the condition: the price, the percent move or the RSI. */
  observedValue: number | null
}

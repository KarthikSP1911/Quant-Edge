import type { Alert, CreateAlertInput, UpdateAlertInput } from '@/types/alert'
import { graphqlRequest } from './client'
import { apiRequest } from '@/lib/api/client'

const ALERTS_QUERY = /* GraphQL */ `
  query Alerts {
    alerts {
      id
      company {
        symbol
        name
        logoUrl
      }
      conditionType
      threshold
      status
      cooldownSeconds
      lastFiredAt
      createdAt
    }
  }
`

export async function fetchAlerts(): Promise<Alert[]> {
  const data = await graphqlRequest<{ alerts: Alert[] }>(ALERTS_QUERY)
  return data.alerts
}

// Writes are REST (CLAUDE.md API Design Rules): /api/alerts.
export function createAlert(input: CreateAlertInput): Promise<Alert> {
  return apiRequest<Alert>('/api/alerts', { method: 'POST', body: JSON.stringify(input) })
}

export function updateAlert(id: string, input: UpdateAlertInput): Promise<Alert> {
  return apiRequest<Alert>(`/api/alerts/${id}`, { method: 'PUT', body: JSON.stringify(input) })
}

export function deleteAlert(id: string): Promise<void> {
  return apiRequest<void>(`/api/alerts/${id}`, { method: 'DELETE' })
}

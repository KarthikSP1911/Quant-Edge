'use client'

import { useQuery } from '@tanstack/react-query'
import {
  fetchModelCard,
  fetchPortfolioRisk,
  fetchRiskForecast,
  fetchRiskHistory,
  fetchRiskRanking,
} from '@/lib/graphql/risk'

// Forecasts change once per trading day, so there's no point refetching them often.
const STALE_MS = 15 * 60 * 1000

export function useRiskForecast(symbol: string) {
  return useQuery({
    queryKey: ['risk', 'forecast', symbol],
    queryFn: () => fetchRiskForecast(symbol),
    staleTime: STALE_MS,
  })
}

export function useRiskHistory(symbol: string, days = 120) {
  return useQuery({
    queryKey: ['risk', 'history', symbol, days],
    queryFn: () => fetchRiskHistory(symbol, days),
    staleTime: STALE_MS,
  })
}

export function useRiskRanking() {
  return useQuery({
    queryKey: ['risk', 'ranking'],
    queryFn: fetchRiskRanking,
    staleTime: STALE_MS,
  })
}

export function usePortfolioRisk() {
  return useQuery({
    queryKey: ['risk', 'portfolio'],
    queryFn: fetchPortfolioRisk,
    staleTime: STALE_MS,
  })
}

export function useModelCard() {
  return useQuery({
    queryKey: ['risk', 'modelCard'],
    queryFn: fetchModelCard,
    staleTime: 60 * 60 * 1000,
  })
}

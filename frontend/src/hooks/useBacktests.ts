'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchBacktestRun, fetchBacktestRuns, runBacktest } from '@/lib/graphql/backtest'
import type { RunBacktestInput } from '@/types/backtest'

export function useBacktestRuns() {
  return useQuery({
    queryKey: ['backtests'],
    queryFn: () => fetchBacktestRuns(20),
  })
}

/** A saved run never changes, so it's cached for good once loaded. */
export function useBacktestRun(id: string | null) {
  return useQuery({
    queryKey: ['backtest', id],
    queryFn: () => fetchBacktestRun(id as string),
    enabled: !!id,
    staleTime: Infinity,
  })
}

export function useRunBacktest() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: (input: RunBacktestInput) => runBacktest(input),
    onSuccess: (run) => {
      queryClient.setQueryData(['backtest', run.id], run)
      void queryClient.invalidateQueries({ queryKey: ['backtests'] })
    },
  })
}

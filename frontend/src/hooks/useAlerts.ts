'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createAlert, deleteAlert, fetchAlerts, updateAlert } from '@/lib/graphql/alerts'
import type { Alert, CreateAlertInput, UpdateAlertInput } from '@/types/alert'

export const ALERTS_QUERY_KEY = ['alerts']

export function useAlerts() {
  return useQuery({
    queryKey: ALERTS_QUERY_KEY,
    queryFn: fetchAlerts,
  })
}

export function useCreateAlert() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: (input: CreateAlertInput) => createAlert(input),
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ALERTS_QUERY_KEY })
    },
  })
}

/** Optimistic: the row reflects the change (e.g. pause/resume) before the server answers. */
export function useUpdateAlert() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: ({ id, input }: { id: string; input: UpdateAlertInput }) => updateAlert(id, input),
    onMutate: async ({ id, input }) => {
      await queryClient.cancelQueries({ queryKey: ALERTS_QUERY_KEY })
      const previous = queryClient.getQueryData<Alert[]>(ALERTS_QUERY_KEY)
      queryClient.setQueryData<Alert[]>(ALERTS_QUERY_KEY, (current) =>
        current?.map((alert) => (alert.id === id ? { ...alert, ...input } : alert)),
      )
      return { previous }
    },
    onError: (_err, _vars, context) => {
      if (context?.previous) queryClient.setQueryData(ALERTS_QUERY_KEY, context.previous)
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ALERTS_QUERY_KEY })
    },
  })
}

export function useDeleteAlert() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: (id: string) => deleteAlert(id),
    onMutate: async (id: string) => {
      await queryClient.cancelQueries({ queryKey: ALERTS_QUERY_KEY })
      const previous = queryClient.getQueryData<Alert[]>(ALERTS_QUERY_KEY)
      queryClient.setQueryData<Alert[]>(ALERTS_QUERY_KEY, (current) =>
        current?.filter((alert) => alert.id !== id),
      )
      return { previous }
    },
    onError: (_err, _id, context) => {
      if (context?.previous) queryClient.setQueryData(ALERTS_QUERY_KEY, context.previous)
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ALERTS_QUERY_KEY })
    },
  })
}

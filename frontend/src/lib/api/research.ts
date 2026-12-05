import { apiRequest } from '@/lib/api/client'

export const triggerResearch = (
  symbol: string,
  objective?: string,
  attachmentIds?: string[],
): Promise<{ sessionId: string }> =>
  apiRequest<{ sessionId: string }>(`/api/v1/agent/research/${encodeURIComponent(symbol)}`, {
    method: 'POST',
    body: JSON.stringify({
      ...(objective ? { objective } : {}),
      ...(attachmentIds && attachmentIds.length > 0 ? { attachmentIds } : {}),
    }),
  })

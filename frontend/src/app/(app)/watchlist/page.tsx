'use client'

import { useMemo, useState } from 'react'
import { useRemoveFromWatchlist, useWatchlist } from '@/hooks/useWatchlist'
import { useRiskRanking } from '@/hooks/useRisk'
import type { RiskForecast } from '@/types/risk'
import WatchlistTable from '@/components/watchlist/WatchlistTable'
import {
  WatchlistEmpty,
  WatchlistError,
  WatchlistTableSkeleton,
} from '@/components/watchlist/WatchlistStates'

export default function WatchlistPage() {
  const { data: companies, isPending, isError, refetch } = useWatchlist()
  const removeMutation = useRemoveFromWatchlist()
  const [removingSymbol, setRemovingSymbol] = useState<string | null>(null)
  const { data: ranking } = useRiskRanking()
  const [sortByRisk, setSortByRisk] = useState(false)

  const riskBySymbol = useMemo(() => {
    if (!ranking || ranking.length === 0) return undefined
    return Object.fromEntries(ranking.map((r) => [r.symbol, r])) as Record<string, RiskForecast>
  }, [ranking])

  const visible = useMemo(() => {
    if (!companies || !sortByRisk || !riskBySymbol) return companies
    const vol = (symbol: string) => riskBySymbol[symbol]?.predictedVol ?? -1
    return [...companies].sort((a, b) => vol(b.symbol) - vol(a.symbol))
  }, [companies, sortByRisk, riskBySymbol])

  const handleRemove = (symbol: string) => {
    setRemovingSymbol(symbol)
    removeMutation.mutate(symbol, {
      onSettled: () => setRemovingSymbol(null),
    })
  }

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold text-[var(--color-text-primary)]">Watchlist</h1>
          <p className="text-sm text-[var(--color-text-secondary)]">
            Companies you&apos;re keeping an eye on.
          </p>
        </div>
        {riskBySymbol && (
          <label className="flex cursor-pointer items-center gap-2 text-sm text-[var(--color-text-secondary)]">
            <input
              type="checkbox"
              checked={sortByRisk}
              onChange={(e) => setSortByRisk(e.target.checked)}
              className="accent-[var(--color-accent-blue)]"
            />
            Rank by AI forecast risk
          </label>
        )}
      </div>

      {isPending && <WatchlistTableSkeleton />}
      {isError && <WatchlistError onRetry={() => refetch()} />}
      {!isPending && !isError && companies && companies.length === 0 && <WatchlistEmpty />}
      {!isPending && !isError && visible && visible.length > 0 && (
        <WatchlistTable
          companies={visible}
          onRemove={handleRemove}
          removingSymbol={removingSymbol}
          risk={riskBySymbol}
        />
      )}
    </div>
  )
}

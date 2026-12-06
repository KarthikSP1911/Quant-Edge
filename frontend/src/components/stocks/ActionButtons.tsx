'use client'

import Link from 'next/link'
import { Bell, Bot, FlaskConical, Star } from 'lucide-react'
import { useState } from 'react'
import OrderTicket from '@/components/trade/OrderTicket'
import CreateAlertDialog from '@/components/alerts/CreateAlertDialog'
import { useAddToWatchlist, useRemoveFromWatchlist, useWatchlist } from '@/hooks/useWatchlist'
import type { OrderSide } from '@/types/order'
import ResearchAgentPanel from './ResearchAgentPanel'

export default function ActionButtons({ symbol, price }: { symbol: string; price: number }) {
  const [tradeSide, setTradeSide] = useState<OrderSide | null>(null)
  const [showResearch, setShowResearch] = useState(false)
  const [showAlert, setShowAlert] = useState(false)

  const { data: watchlist } = useWatchlist()
  const addMutation = useAddToWatchlist()
  const removeMutation = useRemoveFromWatchlist()

  const isWatched = watchlist?.some((company) => company.symbol === symbol) ?? false
  const isToggling = addMutation.isPending || removeMutation.isPending

  const toggleWatchlist = () => {
    if (isWatched) {
      removeMutation.mutate(symbol)
    } else {
      addMutation.mutate(symbol)
    }
  }

  return (
    <div className="flex flex-wrap gap-2">
      <button
        type="button"
        onClick={() => setTradeSide('BUY')}
        className="rounded-md bg-[var(--color-profit)] px-4 py-2 text-sm font-medium text-white transition-opacity hover:opacity-90 active:scale-[0.98]"
      >
        Buy
      </button>
      <button
        type="button"
        onClick={() => setTradeSide('SELL')}
        className="rounded-md bg-[var(--color-loss)] px-4 py-2 text-sm font-medium text-white transition-opacity hover:opacity-90 active:scale-[0.98]"
      >
        Sell
      </button>
      <button
        type="button"
        disabled={isToggling}
        onClick={toggleWatchlist}
        className={`inline-flex items-center gap-2 rounded-md border px-4 py-2 text-sm font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${
          isWatched
            ? 'border-[var(--color-accent-blue)] bg-[var(--color-accent-light)] text-[var(--color-accent-blue)]'
            : 'border-[var(--color-border)] text-[var(--color-text-primary)] hover:bg-[var(--color-sidebar-hover)]'
        }`}
      >
        <Star className={`size-4 ${isWatched ? 'fill-current' : ''}`} />
        {isWatched ? 'Watchlisted' : 'Add to Watchlist'}
      </button>
      <button
        type="button"
        onClick={() => setShowResearch(true)}
        className="inline-flex items-center gap-2 rounded-md border border-[var(--color-border)] px-4 py-2 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
      >
        <Bot className="size-4" />
        Research this stock
      </button>
      <button
        type="button"
        onClick={() => setShowAlert(true)}
        className="inline-flex items-center gap-2 rounded-md border border-[var(--color-border)] px-4 py-2 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
      >
        <Bell className="size-4" />
        Set alert
      </button>
      <Link
        href={`/backtest?symbol=${encodeURIComponent(symbol)}`}
        className="inline-flex items-center gap-2 rounded-md border border-[var(--color-border)] px-4 py-2 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
      >
        <FlaskConical className="size-4" />
        Backtest this stock
      </Link>

      {showAlert && (
        <CreateAlertDialog symbol={symbol} price={price} onClose={() => setShowAlert(false)} />
      )}

      {showResearch && (
        <ResearchAgentPanel symbol={symbol} onClose={() => setShowResearch(false)} />
      )}

      {tradeSide && (
        <OrderTicket
          symbol={symbol}
          side={tradeSide}
          price={price}
          onClose={() => setTradeSide(null)}
        />
      )}
    </div>
  )
}

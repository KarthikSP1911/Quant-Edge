'use client'

import { useModelCard } from '@/hooks/useRisk'
import ModelCardView from '@/components/risk/ModelCardView'

export default function ModelPage() {
  const { data: model, isPending, isError, refetch } = useModelCard()

  return (
    <div className="flex flex-col gap-6">
      <div>
        <h1 className="text-xl font-semibold text-[var(--color-text-primary)]">AI risk model</h1>
        <p className="max-w-3xl text-sm text-[var(--color-text-secondary)]">
          A LightGBM model forecasts each stock’s volatility over the next 5 trading days from
          price, range, volume and market features, and every forecast comes with the drivers behind
          it. Below is how it scores against standard finance baselines on years it never saw in
          training. It runs automatically after each US market close; there is nothing to ask it.
        </p>
      </div>

      {isPending && (
        <div className="h-64 animate-pulse rounded-lg border border-[var(--color-border)] bg-[var(--color-sidebar-hover)]" />
      )}
      {isError && (
        <div className="rounded-lg border border-[var(--color-border)] p-5 text-sm text-[var(--color-text-secondary)]">
          Could not load the model card.{' '}
          <button
            type="button"
            onClick={() => void refetch()}
            className="text-[var(--color-accent-blue)] hover:underline"
          >
            Retry
          </button>
        </div>
      )}
      {!isPending && !isError && !model && (
        <div className="rounded-lg border border-[var(--color-border)] p-5 text-sm text-[var(--color-text-secondary)]">
          The risk model is not enabled on this server (ML_ENABLED=false).
        </div>
      )}
      {model && <ModelCardView model={model} />}
    </div>
  )
}

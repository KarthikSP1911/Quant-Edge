'use client'

import { useState } from 'react'
import Link from 'next/link'
import { usePortfolio } from '@/hooks/usePortfolio'
import PortfolioSummaryHeader from '@/components/portfolio/PortfolioSummaryHeader'
import HoldingsTable from '@/components/portfolio/HoldingsTable'
import ImportScreenshotDialog from '@/components/portfolio/ImportScreenshotDialog'
import ExportButtons from '@/components/shared/ExportButtons'
import {
  PortfolioEmpty,
  PortfolioError,
  PortfolioSummarySkeleton,
  PortfolioTableSkeleton,
} from '@/components/portfolio/PortfolioListStates'

export default function PortfolioPage() {
  const { data: portfolio, isPending, isError, refetch } = usePortfolio()
  const [importing, setImporting] = useState(false)

  return (
    <div className="flex flex-col gap-6">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold text-[var(--color-text-primary)]">Portfolio</h1>
          <p className="text-sm text-[var(--color-text-secondary)]">
            Track your simulated holdings and performance.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setImporting(true)}
            className="shrink-0 rounded-md border border-[var(--color-border)] px-3 py-1.5 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
          >
            Import from screenshot
          </button>
          <Link
            href="/portfolio/time-machine"
            className="shrink-0 rounded-md border border-[var(--color-border)] px-3 py-1.5 text-sm font-medium text-[var(--color-text-primary)] transition-colors hover:bg-[var(--color-sidebar-hover)]"
          >
            Time Machine
          </Link>
          <ExportButtons />
        </div>
      </div>

      {isPending && (
        <>
          <PortfolioSummarySkeleton />
          <PortfolioTableSkeleton />
        </>
      )}

      {isError && <PortfolioError onRetry={() => refetch()} />}

      {!isPending && !isError && portfolio && (
        <>
          <PortfolioSummaryHeader summary={portfolio.summary} />
          {portfolio.holdings.length === 0 ? (
            <PortfolioEmpty />
          ) : (
            <HoldingsTable holdings={portfolio.holdings} />
          )}
        </>
      )}

      {importing && <ImportScreenshotDialog onClose={() => setImporting(false)} />}
    </div>
  )
}

'use client'

import { useMemo, useRef, useState } from 'react'
import { toast } from 'sonner'
import { useCompanies } from '@/hooks/useCompanies'
import { useAddToWatchlist } from '@/hooks/useWatchlist'
import { importPortfolioScreenshot } from '@/lib/api/multimodal'
import type { ImportedHolding, PortfolioImportResult } from '@/types/multimodal'

interface EditableRow extends ImportedHolding {
  selected: boolean
}

function formatNumber(value: number | null, digits = 2) {
  return value == null ? '—' : value.toLocaleString(undefined, { maximumFractionDigits: digits })
}

// Reads a holdings screenshot from another broker with the Portfolio Extractor agent and shows
// what it read for the user to check. Each row was already checked against QuantEdge's own data;
// anything unconfirmed is flagged. The only action is adding tickers to the watchlist: nothing
// is ever bought or sold from here.
export default function ImportScreenshotDialog({ onClose }: { onClose: () => void }) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [reading, setReading] = useState(false)
  const [result, setResult] = useState<PortfolioImportResult | null>(null)
  const [rows, setRows] = useState<EditableRow[]>([])
  const [adding, setAdding] = useState(false)
  const { data: companies } = useCompanies()
  const addToWatchlist = useAddToWatchlist()

  const knownSymbols = useMemo(
    () => new Set((companies ?? []).map((c) => c.symbol.toUpperCase())),
    [companies],
  )

  const read = async (file: File) => {
    if (file.type !== 'image/png' && file.type !== 'image/jpeg') {
      toast.error('Choose a PNG or JPEG screenshot.')
      return
    }
    setReading(true)
    try {
      const imported = await importPortfolioScreenshot(file)
      setResult(imported)
      setRows(imported.holdings.map((h) => ({ ...h, selected: h.status === 'CONFIRMED' })))
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Could not read the screenshot.')
    } finally {
      setReading(false)
    }
  }

  const updateSymbol = (index: number, symbol: string) => {
    setRows((prev) =>
      prev.map((row, i) => (i === index ? { ...row, symbol: symbol.toUpperCase() || null } : row)),
    )
  }

  const isKnown = (row: EditableRow) => !!row.symbol && knownSymbols.has(row.symbol)
  const chosen = rows.filter((row) => row.selected && isKnown(row))

  const addChosen = async () => {
    setAdding(true)
    let added = 0
    for (const symbol of new Set(chosen.map((row) => row.symbol as string))) {
      try {
        await addToWatchlist.mutateAsync(symbol)
        added++
      } catch {
        // Already on the watchlist, most likely; keep going with the rest.
      }
    }
    setAdding(false)
    toast.success(`Added ${added} ${added === 1 ? 'stock' : 'stocks'} to your watchlist.`)
    onClose()
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-labelledby="import-screenshot-title"
    >
      <div className="flex max-h-[90vh] w-full max-w-3xl flex-col overflow-hidden rounded-xl border border-[var(--color-border)] bg-white shadow-2xl">
        <div className="flex items-center justify-between border-b border-[var(--color-border)] p-4">
          <h2
            id="import-screenshot-title"
            className="text-lg font-semibold text-[var(--color-text-primary)]"
          >
            Import holdings from a screenshot
          </h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-md text-[var(--color-text-secondary)] transition-colors hover:bg-[var(--color-sidebar-hover)] hover:text-[var(--color-text-primary)]"
          >
            ✕
          </button>
        </div>

        <div className="flex flex-1 flex-col gap-4 overflow-y-auto p-4">
          {!result && (
            <div
              onDragOver={(e) => e.preventDefault()}
              onDrop={(e) => {
                e.preventDefault()
                const file = e.dataTransfer.files[0]
                if (file && !reading) void read(file)
              }}
              className="flex flex-col items-center gap-3 rounded-lg border border-dashed border-[var(--color-border)] px-6 py-12 text-center"
            >
              <input
                ref={inputRef}
                type="file"
                accept="image/png,image/jpeg"
                hidden
                onChange={(e) => {
                  const file = e.target.files?.[0]
                  if (file) void read(file)
                  e.target.value = ''
                }}
              />
              {reading ? (
                <>
                  <span className="h-5 w-5 animate-spin rounded-full border-2 border-[var(--color-accent-blue)] border-t-transparent" />
                  <p className="text-sm text-[var(--color-text-secondary)]">
                    The Portfolio Extractor is reading your screenshot, then each row is checked
                    against QuantEdge market data...
                  </p>
                </>
              ) : (
                <>
                  <p className="text-sm font-medium text-[var(--color-text-primary)]">
                    Drop a screenshot of your holdings page from another broker
                  </p>
                  <p className="max-w-md text-xs text-[var(--color-text-secondary)]">
                    Crop out account numbers and anything personal first. The image is stored for 7
                    days, then deleted.
                  </p>
                  <button
                    type="button"
                    onClick={() => inputRef.current?.click()}
                    className="rounded-md bg-[var(--color-accent-blue)] px-4 py-2 text-sm font-medium text-white transition-opacity hover:opacity-90"
                  >
                    Choose screenshot
                  </button>
                </>
              )}
            </div>
          )}

          {result && rows.length === 0 && (
            <p className="text-sm text-[var(--color-text-secondary)]">
              No positions could be read from that screenshot. Try a sharper, uncropped image of the
              holdings table.
            </p>
          )}

          {result && rows.length > 0 && (
            <>
              <p className="text-xs text-[var(--color-text-secondary)]">
                Read by AI from your screenshot
                {result.currency ? ` (values in ${result.currency})` : ''}. Rows marked “Check” did
                not match QuantEdge data: fix the ticker or leave them out.
              </p>
              <div className="overflow-x-auto rounded-lg border border-[var(--color-border)]">
                <table className="w-full text-sm">
                  <thead className="bg-[var(--color-sidebar-hover)] text-left text-xs text-[var(--color-text-secondary)]">
                    <tr>
                      <th className="w-8 px-3 py-2" />
                      <th className="px-3 py-2 font-medium">As shown</th>
                      <th className="px-3 py-2 font-medium">Ticker</th>
                      <th className="px-3 py-2 text-right font-medium">Shares</th>
                      <th className="px-3 py-2 text-right font-medium">Avg cost</th>
                      <th className="px-3 py-2 font-medium">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((row, i) => {
                      const known = isKnown(row)
                      return (
                        <tr key={i} className="border-t border-[var(--color-border)] align-top">
                          <td className="px-3 py-2">
                            <input
                              type="checkbox"
                              checked={row.selected && known}
                              disabled={!known}
                              aria-label={`Add ${row.symbol ?? row.rawName} to watchlist`}
                              onChange={(e) =>
                                setRows((prev) =>
                                  prev.map((r, j) =>
                                    j === i ? { ...r, selected: e.target.checked } : r,
                                  ),
                                )
                              }
                            />
                          </td>
                          <td className="px-3 py-2 text-[var(--color-text-primary)]">
                            {row.rawName}
                            {row.companyName && row.companyName !== row.rawName && (
                              <span className="block text-xs text-[var(--color-text-muted)]">
                                {row.companyName}
                              </span>
                            )}
                          </td>
                          <td className="px-3 py-2">
                            <input
                              type="text"
                              value={row.symbol ?? ''}
                              onChange={(e) => updateSymbol(i, e.target.value)}
                              placeholder="Ticker"
                              aria-label={`Ticker for ${row.rawName}`}
                              className={`w-20 rounded border px-2 py-1 text-xs uppercase focus:outline-none ${
                                known
                                  ? 'border-[var(--color-border)]'
                                  : 'border-[var(--color-warning)]'
                              }`}
                            />
                          </td>
                          <td className="px-3 py-2 text-right tabular-nums">
                            {formatNumber(row.quantity, 4)}
                          </td>
                          <td className="px-3 py-2 text-right tabular-nums">
                            {formatNumber(row.avgCost)}
                          </td>
                          <td className="px-3 py-2">
                            {row.status === 'CONFIRMED' ? (
                              <span className="rounded-full bg-[var(--color-profit)]/10 px-2 py-0.5 text-xs font-medium text-[var(--color-profit)]">
                                Confirmed
                              </span>
                            ) : (
                              <span className="rounded-full bg-[var(--color-warning)]/15 px-2 py-0.5 text-xs font-medium text-[var(--color-text-primary)]">
                                Check
                              </span>
                            )}
                            {row.notes.map((note) => (
                              <span
                                key={note}
                                className="mt-1 block max-w-xs text-xs text-[var(--color-text-secondary)]"
                              >
                                {note}
                              </span>
                            ))}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </div>

        {result && (
          <div className="flex items-center justify-between gap-3 border-t border-[var(--color-border)] p-4">
            <button
              type="button"
              onClick={() => {
                setResult(null)
                setRows([])
              }}
              className="rounded-md border border-[var(--color-border)] px-3 py-1.5 text-sm text-[var(--color-text-primary)] hover:bg-[var(--color-sidebar-hover)]"
            >
              Try another screenshot
            </button>
            <button
              type="button"
              onClick={() => void addChosen()}
              disabled={chosen.length === 0 || adding}
              className="rounded-md bg-[var(--color-accent-blue)] px-4 py-1.5 text-sm font-medium text-white transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
            >
              {adding ? 'Adding...' : `Add ${chosen.length} to watchlist`}
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

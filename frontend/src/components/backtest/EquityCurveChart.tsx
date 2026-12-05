'use client'

import { useEffect, useRef } from 'react'
import {
  AreaSeries,
  ColorType,
  createChart,
  createSeriesMarkers,
  LineSeries,
  type DeepPartial,
  type ChartOptions,
  type LogicalRange,
  type SeriesMarker,
  type Time,
} from 'lightweight-charts'
import type { BacktestResult } from '@/types/backtest'

const STRATEGY_COLOR = '#2563EB'
const BENCHMARK_COLOR = '#94A3B8'

function baseOptions(height: number): DeepPartial<ChartOptions> {
  return {
    height,
    layout: {
      background: { type: ColorType.Solid, color: '#FFFFFF' },
      textColor: '#64748B',
      fontFamily: 'var(--font-sans), Inter, sans-serif',
    },
    grid: { vertLines: { color: '#F1F5F9' }, horzLines: { color: '#F1F5F9' } },
    rightPriceScale: { borderColor: '#E2E8F0' },
    timeScale: { borderColor: '#E2E8F0' },
  }
}

/** Keeps a chart as wide as its container (same guard as PriceChart against resize loops). */
function observeWidth(container: HTMLDivElement, apply: (width: number) => void) {
  let lastWidth = container.clientWidth
  const observer = new ResizeObserver((entries) => {
    const { width } = entries[0].contentRect
    if (Math.abs(width - lastWidth) < 1) return
    lastWidth = width
    apply(width)
  })
  observer.observe(container)
  return observer
}

/**
 * Account value of the strategy against SPY buy-and-hold from the same capital, with buy (▲) and
 * sell (▼) markers at each fill, and the strategy's drawdown underneath.
 */
export default function EquityCurveChart({ result }: { result: BacktestResult }) {
  const equityRef = useRef<HTMLDivElement>(null)
  const drawdownRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const equityEl = equityRef.current
    const drawdownEl = drawdownRef.current
    if (!equityEl || !drawdownEl) return

    const equity = createChart(equityEl, {
      ...baseOptions(320),
      localization: { priceFormatter: (v: number) => `$${Math.round(v).toLocaleString('en-US')}` },
    })
    const benchmark = equity.addSeries(LineSeries, {
      color: BENCHMARK_COLOR,
      lineWidth: 2,
      title: 'SPY',
    })
    benchmark.setData(result.benchmarkCurve.map((p) => ({ time: p.date as Time, value: p.value })))
    const strategy = equity.addSeries(LineSeries, {
      color: STRATEGY_COLOR,
      lineWidth: 2,
      title: 'Strategy',
    })
    strategy.setData(result.equityCurve.map((p) => ({ time: p.date as Time, value: p.value })))

    const markers: SeriesMarker<Time>[] = []
    for (const t of result.trades) {
      markers.push({
        time: t.entryDate as Time,
        position: 'belowBar',
        shape: 'arrowUp',
        color: '#16A34A',
        text: 'B',
      })
      if (t.exitDate) {
        markers.push({
          time: t.exitDate as Time,
          position: 'aboveBar',
          shape: 'arrowDown',
          color: '#DC2626',
          text: 'S',
        })
      }
    }
    markers.sort((a, b) => String(a.time).localeCompare(String(b.time)))
    createSeriesMarkers(strategy, markers)
    equity.timeScale().fitContent()

    const drawdown = createChart(drawdownEl, {
      ...baseOptions(140),
      localization: { priceFormatter: (v: number) => `${v.toFixed(0)}%` },
    })
    const area = drawdown.addSeries(AreaSeries, {
      lineColor: '#DC2626',
      topColor: 'rgba(220, 38, 38, 0.05)',
      bottomColor: 'rgba(220, 38, 38, 0.25)',
      lineWidth: 1,
      invertFilledArea: true,
    })
    area.setData(result.drawdownCurve.map((p) => ({ time: p.date as Time, value: p.value * 100 })))
    drawdown.timeScale().fitContent()

    // Scrolling or zooming one chart moves the other.
    const syncToDrawdown = (range: LogicalRange | null) => {
      if (range) drawdown.timeScale().setVisibleLogicalRange(range)
    }
    equity.timeScale().subscribeVisibleLogicalRangeChange(syncToDrawdown)

    const observers = [
      observeWidth(equityEl, (width) => equity.applyOptions({ width })),
      observeWidth(drawdownEl, (width) => drawdown.applyOptions({ width })),
    ]

    return () => {
      observers.forEach((o) => o.disconnect())
      equity.timeScale().unsubscribeVisibleLogicalRangeChange(syncToDrawdown)
      equity.remove()
      drawdown.remove()
    }
  }, [result])

  return (
    <div className="flex flex-col gap-2 rounded-lg border border-[var(--color-border)] bg-white p-4">
      <div className="flex flex-wrap items-center gap-4 text-sm">
        <span className="flex items-center gap-2">
          <span
            aria-hidden
            className="h-0.5 w-4 rounded-full"
            style={{ backgroundColor: STRATEGY_COLOR }}
          />
          <span className="font-medium text-[var(--color-text-primary)]">Strategy</span>
        </span>
        <span className="flex items-center gap-2">
          <span
            aria-hidden
            className="h-0.5 w-4 rounded-full"
            style={{ backgroundColor: BENCHMARK_COLOR }}
          />
          <span className="font-medium text-[var(--color-text-primary)]">SPY buy &amp; hold</span>
        </span>
        <span className="text-xs text-[var(--color-text-muted)]">▲ buy · ▼ sell</span>
      </div>
      <div ref={equityRef} className="w-full" />
      <p className="text-xs font-medium text-[var(--color-text-secondary)]">Drawdown</p>
      <div ref={drawdownRef} className="w-full" />
    </div>
  )
}

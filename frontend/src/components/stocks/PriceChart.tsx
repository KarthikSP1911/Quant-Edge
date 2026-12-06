'use client'

import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import {
  CandlestickSeries,
  createChart,
  LineSeries,
  type IChartApi,
  type ISeriesApi,
  type UTCTimestamp,
} from 'lightweight-charts'
import { chartThemeOptions, LIGHT_CHART, useChartPalette } from '@/lib/chartTheme'
import type { Candle } from '@/types/stock'
import { computeBollingerBands } from '@/lib/utils/indicators'
import { uploadAttachment } from '@/lib/api/multimodal'
import ResearchAgentPanel from '@/components/stocks/ResearchAgentPanel'

export interface ChartOverlays {
  bollinger: boolean
}

function toTime(isoString: string): UTCTimestamp {
  return (new Date(isoString).getTime() / 1000) as UTCTimestamp
}

export default function PriceChart({
  candles,
  overlays,
  symbol,
}: {
  candles: Candle[]
  overlays: ChartOverlays
  // When set, shows "Ask about this chart", which sends a snapshot of the chart as drawn
  // (including overlays) to the Chart Vision specialist.
  symbol?: string
}) {
  const [capturing, setCapturing] = useState(false)
  const [chartRun, setChartRun] = useState<{ attachmentId: string; key: number } | null>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const chartRef = useRef<IChartApi | null>(null)
  const palette = useChartPalette()
  const candleSeriesRef = useRef<ISeriesApi<'Candlestick'> | null>(null)
  const bollingerSeriesRef = useRef<ISeriesApi<'Line'>[]>([])

  useEffect(() => {
    const container = containerRef.current
    if (!container) return

    const chart = createChart(container, {
      height: 360,
      ...chartThemeOptions(LIGHT_CHART),
      // timeVisible lets the axis show HH:MM for intraday (1D) candles instead of
      // collapsing every bar in the day down to the same date label.
      timeScale: { borderColor: LIGHT_CHART.border, timeVisible: true, secondsVisible: false },
    })

    const candleSeries = chart.addSeries(CandlestickSeries, {
      upColor: '#16A34A',
      downColor: '#DC2626',
      borderVisible: false,
      wickUpColor: '#16A34A',
      wickDownColor: '#DC2626',
    })

    chartRef.current = chart
    candleSeriesRef.current = candleSeries

    let lastWidth = container.clientWidth
    const resizeObserver = new ResizeObserver((entries) => {
      const { width } = entries[0].contentRect
      // Guard against redundant applyOptions calls, which can otherwise cascade into a
      // ResizeObserver feedback loop when several charts on the page resize at once.
      if (Math.abs(width - lastWidth) < 1) return
      lastWidth = width
      chart.applyOptions({ width })
    })
    resizeObserver.observe(container)

    return () => {
      resizeObserver.disconnect()
      chart.remove()
      chartRef.current = null
      candleSeriesRef.current = null
      bollingerSeriesRef.current = []
    }
  }, [])

  // Repaint the chart chrome when the light/dark theme changes.
  useEffect(() => {
    chartRef.current?.applyOptions(chartThemeOptions(palette))
  }, [palette])

  useEffect(() => {
    const candleSeries = candleSeriesRef.current
    if (!candleSeries) return

    candleSeries.setData(
      candles.map((c) => ({
        time: toTime(c.time),
        open: c.open,
        high: c.high,
        low: c.low,
        close: c.close,
      })),
    )
    chartRef.current?.timeScale().fitContent()
  }, [candles])

  useEffect(() => {
    const chart = chartRef.current
    if (!chart) return

    bollingerSeriesRef.current.forEach((series) => {
      try {
        chart.removeSeries(series)
      } catch {
        // chart already disposed
      }
    })
    bollingerSeriesRef.current = []

    if (!overlays.bollinger) return

    const bands = computeBollingerBands(candles)
    const lines: { data: { time: string; value: number }[]; color: string }[] = [
      { data: bands.upper, color: '#2563EB' },
      { data: bands.middle, color: '#94A3B8' },
      { data: bands.lower, color: '#2563EB' },
    ]

    bollingerSeriesRef.current = lines.map(({ data, color }) => {
      const series = chart.addSeries(LineSeries, {
        color,
        lineWidth: 1,
        crosshairMarkerVisible: false,
      })
      series.setData(data.map((p) => ({ time: toTime(p.time), value: p.value })))
      return series
    })
  }, [candles, overlays.bollinger])

  const askAboutChart = async () => {
    const chart = chartRef.current
    if (!chart || !symbol) return
    setCapturing(true)
    try {
      const canvas = chart.takeScreenshot()
      const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/png'))
      if (!blob) throw new Error('Could not capture the chart.')
      const attachment = await uploadAttachment(blob, 'CHART_IMAGE', `${symbol}-chart.png`)
      setChartRun((prev) => ({ attachmentId: attachment.id, key: (prev?.key ?? 0) + 1 }))
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Could not capture the chart.')
    } finally {
      setCapturing(false)
    }
  }

  return (
    <div className="relative w-full">
      <div ref={containerRef} className="w-full" />
      {symbol && (
        <button
          type="button"
          onClick={() => void askAboutChart()}
          disabled={capturing || candles.length === 0}
          className="absolute left-2 top-2 z-10 rounded-md border border-[var(--color-border)] bg-[var(--color-card-bg)]/90 px-2.5 py-1 text-xs font-medium text-[var(--color-accent-blue)] shadow-sm transition-colors hover:bg-[var(--color-accent-light)] disabled:cursor-not-allowed disabled:opacity-50"
        >
          {capturing ? 'Capturing...' : 'Ask about this chart'}
        </button>
      )}
      {symbol && chartRun && (
        <ResearchAgentPanel
          key={chartRun.key}
          symbol={symbol}
          objective={`Read the attached ${symbol} chart (trend, key levels, patterns), verify what it shows against market data, and say what it means for ${symbol} now.`}
          attachmentIds={[chartRun.attachmentId]}
          onClose={() => setChartRun(null)}
        />
      )}
    </div>
  )
}

'use client'

import { useTheme } from 'next-themes'
import { ColorType, type ChartOptions, type DeepPartial } from 'lightweight-charts'

/** Chart chrome colours. lightweight-charts draws on a canvas, so it can't read CSS variables. */
export interface ChartPalette {
  background: string
  text: string
  grid: string
  border: string
}

export const LIGHT_CHART: ChartPalette = {
  background: '#FFFFFF',
  text: '#64748B',
  grid: '#E2E8F0',
  border: '#E2E8F0',
}

// Mirrors the .dark brand tokens in globals.css (card bg, secondary text, border).
const DARK: ChartPalette = {
  background: '#111827',
  text: '#94A3B8',
  grid: '#1E293B',
  border: '#263244',
}

/** The palette for the resolved light/dark theme; a stable object, safe as an effect dependency. */
export function useChartPalette(): ChartPalette {
  const { resolvedTheme } = useTheme()
  return resolvedTheme === 'dark' ? DARK : LIGHT_CHART
}

/** Background, text, grid and scale borders for a chart, for createChart or applyOptions. */
export function chartThemeOptions(palette: ChartPalette): DeepPartial<ChartOptions> {
  return {
    layout: {
      background: { type: ColorType.Solid, color: palette.background },
      textColor: palette.text,
      fontFamily: 'var(--font-sans), Inter, sans-serif',
    },
    grid: { vertLines: { color: palette.grid }, horzLines: { color: palette.grid } },
    rightPriceScale: { borderColor: palette.border },
    timeScale: { borderColor: palette.border },
  }
}

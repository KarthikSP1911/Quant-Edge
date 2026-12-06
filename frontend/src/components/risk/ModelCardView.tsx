'use client'

import { useMemo } from 'react'
import IndicatorPanel from '@/components/stocks/IndicatorPanel'
import type { ModelCard } from '@/types/risk'

const card = 'rounded-lg border border-[var(--color-border)] bg-[var(--color-card-bg)] p-5'
const h2 = 'mb-1 text-sm font-semibold text-[var(--color-text-primary)]'
const note = 'mb-4 text-xs text-[var(--color-text-secondary)]'

function Stat({ label, value, sub }: { label: string; value: string; sub?: string }) {
  return (
    <div className={card}>
      <div className="text-xs text-[var(--color-text-secondary)]">{label}</div>
      <div className="text-2xl font-semibold text-[var(--color-text-primary)]">{value}</div>
      {sub && <div className="text-xs text-[var(--color-text-muted)]">{sub}</div>}
    </div>
  )
}

function MetricsTable({ model }: { model: ModelCard }) {
  const best = {
    rmse: Math.min(...model.overall.map((m) => m.rmse)),
    mae: Math.min(...model.overall.map((m) => m.mae)),
    r2: Math.max(...model.overall.map((m) => m.r2)),
    qlike: Math.min(...model.overall.map((m) => m.qlike)),
  }
  const cell = (v: number, b: number) =>
    `px-4 py-2 text-right tabular-nums ${v === b ? 'font-semibold text-[var(--color-accent-blue)]' : ''}`
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead>
          <tr className="border-b border-[var(--color-border)] text-xs text-[var(--color-text-secondary)]">
            <th className="px-4 py-2 font-medium">Model</th>
            <th className="px-4 py-2 text-right font-medium">RMSE ↓</th>
            <th className="px-4 py-2 text-right font-medium">MAE ↓</th>
            <th className="px-4 py-2 text-right font-medium">R² ↑</th>
            <th className="px-4 py-2 text-right font-medium">QLIKE ↓</th>
          </tr>
        </thead>
        <tbody>
          {model.overall.map((m) => (
            <tr key={m.model} className="border-b border-[var(--color-border)] last:border-b-0">
              <td className="px-4 py-2 text-[var(--color-text-primary)]">{m.label}</td>
              <td className={cell(m.rmse, best.rmse)}>{m.rmse.toFixed(3)}</td>
              <td className={cell(m.mae, best.mae)}>{m.mae.toFixed(3)}</td>
              <td className={cell(m.r2, best.r2)}>{m.r2.toFixed(3)}</td>
              <td className={cell(m.qlike, best.qlike)}>{m.qlike.toFixed(3)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function ConfusionMatrix({ model }: { model: ModelCard }) {
  const labels = ['LOW', 'NORMAL', 'HIGH']
  const max = Math.max(...model.regime.confusion.flat())
  return (
    <div className="inline-grid grid-cols-[auto_repeat(3,minmax(4.5rem,1fr))] gap-1 text-xs">
      <div />
      {labels.map((l) => (
        <div key={l} className="pb-1 text-center text-[var(--color-text-secondary)]">
          pred. {l}
        </div>
      ))}
      {model.regime.confusion.map((row, i) => (
        <div key={labels[i]} className="contents">
          <div className="flex items-center pr-2 text-[var(--color-text-secondary)]">
            actual {labels[i]}
          </div>
          {row.map((v, j) => {
            const alpha = 0.08 + 0.72 * (v / max)
            return (
              <div
                key={j}
                className="rounded px-2 py-3 text-center tabular-nums"
                style={{
                  backgroundColor: `rgba(37, 99, 235, ${alpha})`,
                  color: alpha > 0.5 ? '#FFFFFF' : 'var(--color-text-primary)',
                }}
              >
                {v.toLocaleString('en-US')}
              </div>
            )
          })}
        </div>
      ))}
    </div>
  )
}

function Scatter({ model }: { model: ModelCard }) {
  const size = 260
  const pad = 30
  const values = model.scatter.flatMap((p) => [p.predicted, p.realized]).sort((a, b) => a - b)
  const top = values[Math.floor(values.length * 0.98)] ?? 1
  const x = (v: number) => pad + (Math.min(v, top) / top) * (size - pad - 8)
  const y = (v: number) => size - pad - (Math.min(v, top) / top) * (size - pad - 8)
  return (
    <svg
      viewBox={`0 0 ${size} ${size}`}
      className="w-full max-w-[320px]"
      role="img"
      aria-label="Predicted versus realized volatility, out-of-sample sample"
    >
      <line
        x1={x(0)}
        y1={y(0)}
        x2={x(top)}
        y2={y(top)}
        stroke="var(--color-text-primary)"
        strokeWidth={1}
      />
      {model.scatter.map((p, i) => (
        <circle
          key={i}
          cx={x(p.predicted)}
          cy={y(p.realized)}
          r={2}
          fill="var(--color-accent-blue)"
          fillOpacity={0.35}
        />
      ))}
      <line x1={pad} y1={size - pad} x2={size - 8} y2={size - pad} stroke="var(--color-border)" />
      <line x1={pad} y1={8} x2={pad} y2={size - pad} stroke="var(--color-border)" />
      <text
        x={size / 2}
        y={size - 8}
        textAnchor="middle"
        fontSize={10}
        fill="var(--color-text-secondary)"
      >
        predicted
      </text>
      <text
        x={10}
        y={size / 2}
        textAnchor="middle"
        fontSize={10}
        fill="var(--color-text-secondary)"
        transform={`rotate(-90 10 ${size / 2})`}
      >
        realized
      </text>
      <text x={x(top)} y={y(top) - 4} textAnchor="end" fontSize={9} fill="var(--color-text-muted)">
        {Math.round(top * 100)}%
      </text>
    </svg>
  )
}

export default function ModelCardView({ model }: { model: ModelCard }) {
  const ours = model.overall.find((m) => m.model === 'lgbm')
  const har = model.overall.find((m) => m.model === 'har')
  const yearsWon = model.byYear.filter((y) => y.lgbmRmse < y.harRmse).length

  const yearSeries = useMemo(() => {
    const at = (year: number) => `${year}-07-01`
    return [
      {
        data: model.byYear.map((y) => ({ time: at(y.year), value: y.lgbmRmse })),
        color: '#2563EB',
      },
      { data: model.byYear.map((y) => ({ time: at(y.year), value: y.harRmse })), color: '#F59E0B' },
      {
        data: model.byYear.map((y) => ({ time: at(y.year), value: y.ewmaRmse })),
        color: '#16A34A',
      },
      {
        data: model.byYear.map((y) => ({ time: at(y.year), value: y.naiveRmse })),
        color: '#94A3B8',
      },
    ]
  }, [model.byYear])

  const maxShare = Math.max(...model.featureImportance.map((f) => f.share))

  return (
    <div className="flex flex-col gap-6">
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat
          label="Out-of-sample R²"
          value={ours ? ours.r2.toFixed(3) : '—'}
          sub={har ? `HAR-RV baseline: ${har.r2.toFixed(3)}` : undefined}
        />
        <Stat
          label="Beats HAR-RV (RMSE)"
          value={`${yearsWon} / ${model.byYear.length}`}
          sub={`test years ${model.testYearStart}–${model.testYearEnd}`}
        />
        <Stat
          label="Risk regime macro-F1"
          value={model.regime.f1Macro.toFixed(3)}
          sub={`HAR-RV ${model.baselineRegimeF1Macro.toFixed(3)} · chance ≈ 0.333`}
        />
        <Stat
          label="Shuffled-target R²"
          value={model.shuffledTargetR2.toFixed(3)}
          sub="leakage check: should be ≤ 0"
        />
      </div>

      <section className={card}>
        <h2 className={h2}>Walk-forward evaluation vs standard baselines</h2>
        <p className={note}>
          For each test year the model is trained only on earlier years (with a 5-day gap so no
          training target overlaps the test year), then scored on that year. Errors are on log
          annualized 5-day volatility; {model.oosRows.toLocaleString('en-US')} out-of-sample
          predictions. QLIKE scores variance forecasts and is the standard loss for volatility. Best
          in blue.
        </p>
        <MetricsTable model={model} />
      </section>

      <IndicatorPanel
        title="RMSE by test year: LightGBM (blue), HAR-RV (amber), EWMA (green), persistence (grey)"
        series={yearSeries}
      />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <section className={card}>
          <h2 className={h2}>Risk regime classification</h2>
          <p className={note}>
            LOW / NORMAL / HIGH = below the 33rd / above the 67th percentile of the stock’s own
            past-year volatility. Accuracy {(model.regime.accuracy * 100).toFixed(1)}%.
          </p>
          <ConfusionMatrix model={model} />
          <table className="mt-4 w-full text-left text-xs">
            <thead>
              <tr className="text-[var(--color-text-secondary)]">
                <th className="py-1 font-medium">Class</th>
                <th className="py-1 text-right font-medium">Precision</th>
                <th className="py-1 text-right font-medium">Recall</th>
                <th className="py-1 text-right font-medium">F1</th>
                <th className="py-1 text-right font-medium">Support</th>
              </tr>
            </thead>
            <tbody>
              {model.regime.classes.map((c) => (
                <tr key={c.label} className="border-t border-[var(--color-border)]">
                  <td className="py-1">{c.label}</td>
                  <td className="py-1 text-right tabular-nums">{c.precision.toFixed(3)}</td>
                  <td className="py-1 text-right tabular-nums">{c.recall.toFixed(3)}</td>
                  <td className="py-1 text-right tabular-nums">{c.f1.toFixed(3)}</td>
                  <td className="py-1 text-right tabular-nums">
                    {c.support.toLocaleString('en-US')}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>

        <section className={card}>
          <h2 className={h2}>Predicted vs realized</h2>
          <p className={note}>
            A random sample of {model.scatter.length} out-of-sample forecasts. Points on the line
            were forecast exactly.
          </p>
          <Scatter model={model} />
        </section>
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <section className={card}>
          <h2 className={h2}>What the model relies on</h2>
          <p className={note}>Share of total split gain in the trained LightGBM model.</p>
          <ul className="flex flex-col gap-2">
            {model.featureImportance.map((f) => (
              <li key={f.feature} className="text-xs">
                <div className="mb-1 flex justify-between">
                  <span className="text-[var(--color-text-primary)]">{f.label}</span>
                  <span className="tabular-nums text-[var(--color-text-secondary)]">
                    {(f.share * 100).toFixed(1)}%
                  </span>
                </div>
                <div className="h-1.5 rounded-full bg-[var(--color-sidebar-hover)]">
                  <div
                    className="h-1.5 rounded-full bg-[var(--color-accent-blue)]"
                    style={{ width: `${(f.share / maxShare) * 100}%` }}
                  />
                </div>
              </li>
            ))}
          </ul>
        </section>

        <section className={card}>
          <h2 className={h2}>Live tracking</h2>
          <p className={note}>
            Every stored forecast is scored once its 5 trading days have passed.
          </p>
          {model.live.evaluated === 0 ? (
            <p className="text-sm text-[var(--color-text-secondary)]">
              No forecast has reached its horizon yet. Check back in a week.
            </p>
          ) : (
            <div className="grid grid-cols-2 gap-4">
              <div>
                <div className="text-xs text-[var(--color-text-secondary)]">Forecasts scored</div>
                <div className="text-xl font-semibold">{model.live.evaluated}</div>
              </div>
              <div>
                <div className="text-xs text-[var(--color-text-secondary)]">Live RMSE</div>
                <div className="text-xl font-semibold">{model.live.rmse?.toFixed(3) ?? '—'}</div>
              </div>
              <div>
                <div className="text-xs text-[var(--color-text-secondary)]">Regime hit rate</div>
                <div className="text-xl font-semibold">
                  {model.live.regimeAccuracy !== null
                    ? `${(model.live.regimeAccuracy * 100).toFixed(1)}%`
                    : '—'}
                </div>
              </div>
            </div>
          )}
          <dl className="mt-6 grid grid-cols-2 gap-y-1 text-xs">
            <dt className="text-[var(--color-text-secondary)]">Model</dt>
            <dd>{model.version}</dd>
            <dt className="text-[var(--color-text-secondary)]">Trained</dt>
            <dd>{model.trainedAt.slice(0, 10)}</dd>
            <dt className="text-[var(--color-text-secondary)]">Training data</dt>
            <dd>
              {model.trainRows.toLocaleString('en-US')} stock-days, {model.dataStart} →{' '}
              {model.dataEnd}
            </dd>
            <dt className="text-[var(--color-text-secondary)]">Symbols</dt>
            <dd>{model.symbols.length} + SPY (market)</dd>
          </dl>
        </section>
      </div>
    </div>
  )
}

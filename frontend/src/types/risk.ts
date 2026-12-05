/** ML volatility forecaster. Volatilities are annualized fractions (0.25 = 25%). */
export type RiskRegime = 'LOW' | 'NORMAL' | 'HIGH'

export interface RiskDriver {
  feature: string
  label: string
  /** Contribution to the log-volatility forecast; positive pushes risk up. */
  impact: number
}

export interface RiskForecast {
  symbol: string
  companyName: string
  asOf: string
  horizonDays: number
  predictedVol: number
  recentVol: number
  typicalVol: number
  regime: RiskRegime
  previousRegime: RiskRegime | null
  probLow: number
  probNormal: number
  probHigh: number
  drivers: RiskDriver[]
  realizedVol: number | null
  modelVersion: string
}

export interface HoldingRisk {
  symbol: string
  name: string
  quantity: number
  marketValue: number
  weight: number
  forecast: RiskForecast | null
}

export interface PortfolioRisk {
  asOf: string | null
  totalValue: number
  coveredValue: number
  predictedVol: number | null
  valueAtRisk95: number | null
  correlationSource: 'MEASURED' | 'ASSUMED_FULL' | 'NONE'
  holdings: HoldingRisk[]
  newlyHighRisk: string[]
}

export interface ModelMetric {
  model: string
  label: string
  rmse: number
  mae: number
  r2: number
  qlike: number
}

export interface ModelCard {
  version: string
  trainedAt: string
  horizonDays: number
  trainRows: number
  symbols: string[]
  dataStart: string
  dataEnd: string
  testYearStart: number
  testYearEnd: number
  oosRows: number
  overall: ModelMetric[]
  byYear: { year: number; lgbmRmse: number; harRmse: number; ewmaRmse: number; naiveRmse: number }[]
  regime: {
    accuracy: number
    f1Macro: number
    classes: { label: string; precision: number; recall: number; f1: number; support: number }[]
    confusion: number[][]
  }
  baselineRegimeF1Macro: number
  featureImportance: { feature: string; label: string; share: number }[]
  scatter: { predicted: number; realized: number }[]
  shuffledTargetR2: number
  live: { evaluated: number; rmse: number | null; regimeAccuracy: number | null }
}

/** Payload of the `risk-alert` SSE event, sent to holders when a stock's regime turns HIGH. */
export interface RiskAlertEvent {
  symbol: string
  companyName: string
  regime: RiskRegime
  previousRegime: RiskRegime | null
  predictedVol: number
  typicalVol: number
  quantity: number
  asOf: string
}

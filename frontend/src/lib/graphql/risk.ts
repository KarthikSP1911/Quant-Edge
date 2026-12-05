import type { ModelCard, PortfolioRisk, RiskForecast } from '@/types/risk'
import { graphqlRequest } from './client'

const FORECAST_FIELDS = /* GraphQL */ `
  symbol
  companyName
  asOf
  horizonDays
  predictedVol
  recentVol
  typicalVol
  regime
  previousRegime
  probLow
  probNormal
  probHigh
  drivers {
    feature
    label
    impact
  }
  realizedVol
  modelVersion
`

export async function fetchRiskForecast(symbol: string): Promise<RiskForecast | null> {
  const data = await graphqlRequest<{ riskForecast: RiskForecast | null }>(
    `query RiskForecast($symbol: String!) { riskForecast(symbol: $symbol) { ${FORECAST_FIELDS} } }`,
    { symbol },
  )
  return data.riskForecast
}

export async function fetchRiskHistory(symbol: string, days: number): Promise<RiskForecast[]> {
  const data = await graphqlRequest<{ riskForecastHistory: RiskForecast[] }>(
    `query RiskHistory($symbol: String!, $days: Int) {
      riskForecastHistory(symbol: $symbol, days: $days) { asOf predictedVol realizedVol regime }
    }`,
    { symbol, days },
  )
  return data.riskForecastHistory
}

export async function fetchRiskRanking(): Promise<RiskForecast[]> {
  const data = await graphqlRequest<{ riskRanking: RiskForecast[] }>(
    `query RiskRanking { riskRanking { ${FORECAST_FIELDS} } }`,
  )
  return data.riskRanking
}

export async function fetchPortfolioRisk(): Promise<PortfolioRisk> {
  const data = await graphqlRequest<{ portfolioRisk: PortfolioRisk }>(
    `query PortfolioRisk {
      portfolioRisk {
        asOf
        totalValue
        coveredValue
        predictedVol
        valueAtRisk95
        correlationSource
        newlyHighRisk
        holdings {
          symbol
          name
          quantity
          marketValue
          weight
          forecast { ${FORECAST_FIELDS} }
        }
      }
    }`,
  )
  return data.portfolioRisk
}

export async function fetchModelCard(): Promise<ModelCard | null> {
  const data = await graphqlRequest<{ modelCard: ModelCard | null }>(
    `query ModelCard {
      modelCard {
        version
        trainedAt
        horizonDays
        trainRows
        symbols
        dataStart
        dataEnd
        testYearStart
        testYearEnd
        oosRows
        overall { model label rmse mae r2 qlike }
        byYear { year lgbmRmse harRmse ewmaRmse naiveRmse }
        regime {
          accuracy
          f1Macro
          classes { label precision recall f1 support }
          confusion
        }
        baselineRegimeF1Macro
        featureImportance { feature label share }
        scatter { predicted realized }
        shuffledTargetR2
        live { evaluated rmse regimeAccuracy }
      }
    }`,
  )
  return data.modelCard
}

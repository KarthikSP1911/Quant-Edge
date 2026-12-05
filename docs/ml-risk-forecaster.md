# ML risk forecaster

QuantEdge forecasts each tracked stock's volatility over the next 5 trading days. A LightGBM
model trained on daily price and volume history makes the forecast, and it runs automatically
after every US market close. Nobody prompts it. Its output shows up as:

- a **risk badge** and **forecast card** on every stock page: forecast volatility, LOW / NORMAL /
  HIGH regime probabilities, the top 3 drivers, and a forecast-vs-realized chart
- a **portfolio risk** card on the dashboard: forecast portfolio volatility, **1-day 95%
  Value-at-Risk** in dollars, and holdings ranked by forecast risk
- a **"Rank by AI forecast risk"** toggle and risk column on the watchlist
- an **automatic alert** (an SSE toast) to everyone holding a stock whose regime has just turned
  HIGH
- a **Risk model** page (`/model`) with the model's evaluation, plus live tracking of every
  stored forecast against what actually happened

It is feature-flagged (`ML_ENABLED`, default off). With the flag off, no request goes to the ML
service, and the risk UI hides itself.

## Why volatility, not price direction

Whether a stock goes up or down next is close to unpredictable from its price history: honest
models land near 50%. Volatility clusters instead, with calm periods followed by calm ones and
turbulent periods by turbulent ones (the basis of ARCH/GARCH). So it can be forecast, and the
forecast can be checked against strong, standard baselines. That makes the claim defensible.

## Architecture

```
 OFFLINE (ml/training)                                   ONLINE (nightly, backend)
 Twelve Data 1day x 5000 bars (21 calls, one-off)        RiskForecastScheduler (22:30 UTC Mon-Fri,
   -> fetch_history -> build_features -> train             ML_RISK_CRON; also once at startup if
   -> artifacts/vol_lgbm.txt, meta.json,                   the table is empty)
      metrics.json, plots/                                   |
                                                           RiskForecastJob
 ml/app (FastAPI, :8001)  <--- POST /v1/volatility/predict   - bars: ChartCache first, then Twelve
   loads the committed artifacts                               Data paced at 8 s (21 calls max)
   features computed by the SAME                             - upsert risk_forecasts (V27)
   quantedge_ml/features.py used in training                 - regime turned HIGH -> SSE `risk-alert`
                                                               to every holder
                                                             - backfill realized_vol of past rows
                                                             - correlation snapshot -> Redis
                                                           RiskQueryService / RiskResolver (GraphQL)
```

- **The ML service is stateless and never calls an external API.** The backend owns every
  market-data call, the cache and the rate limits, and sends the service bars.
- **The service authenticates with a shared secret** (`X-ML-Key` = `ML_SHARED_SECRET`). If the
  secret is unset, `/v1` returns 503 instead of running open.
- **API style follows the rules:**
  - Reads go through GraphQL: `riskForecast`, `riskForecastHistory`, `riskRanking`,
    `portfolioRisk`, `modelCard`.
  - The push goes through SSE: `risk-alert` on the existing per-user stream.
  - The one write, the admin-only `POST /api/admin/ml/risk-forecasts/run`, is REST.
- **Alerts go out over SSE only, not to n8n,** because `notification_outbox.alert_id` is a
  required foreign key to a user-defined `alerts` row. Risk alerts are system-generated, so they
  are also persisted as `risk_forecasts.previous_regime`. The dashboard card lists "turned
  high-risk since the last forecast" for users who were offline.

## Data and labels

- **Source:** Twelve Data daily OHLCV for the 20 seeded companies plus SPY (the market proxy),
  up to 5000 bars each (2007-01 to 2026-12, split-adjusted). That is 21 API calls, made once.
  The raw data is gitignored and can be downloaded again with `python -m training.fetch_history`.
- **Target:** log of the annualized realized volatility over trading days t+1 … t+5. The labels
  come free from the data, so no manual labelling is needed. No training data is synthetic.
- **Features:** 15 features, all using only data up to day t. A test enforces this by changing
  every later bar and checking that no feature on day t changes.
  - realized volatility over 1, 5, 22 and 66 days (the HAR components)
  - Parkinson high-low range volatility, and EWMA volatility
  - a volume z-score, and 1/5/22-day returns
  - the drawdown from the 1-month high, and whether volatility is expanding
  - SPY's own weekly and monthly volatility, and a 66-day beta
- **Regime:** LOW / NORMAL / HIGH means the forecast is below the 33rd percentile or above the
  67th percentile of the stock's own trailing year of weekly realized volatility. The service
  returns those cut-offs, and the backend stores them, so live tracking can score the regime
  call later.

## Model

`LGBMRegressor` (600 trees, learning rate 0.03, 31 leaves, min 200 samples per leaf, 0.8 row and
column subsampling). Gradient-boosted trees are the strongest common choice for tabular features
of this size, train in seconds on CPU, and capture interactions a linear model can't, such as a
volume spike while market volatility is rising.

- **Explanations:** LightGBM's built-in TreeSHAP (`pred_contrib=True`) gives exact
  per-prediction feature contributions, so serving needs no `shap` dependency.
- **Regime probabilities:** these assume the forecast's out-of-sample log error is normally
  distributed, with the measured residual standard deviation (0.49).

## Evaluation (walk-forward, out-of-sample only)

For each test year from 2010 to 2026, the model trains only on earlier rows. A 5-business-day
embargo before the test year stops any training target from overlapping it. It is then scored on
that year. Across the 17 folds that makes 84,187 out-of-sample predictions. The same splits score
three standard baselines:

- **Persistence:** last week's realized volatility.
- **EWMA:** RiskMetrics, λ = 0.94.
- **HAR-RV:** Corsi (2009). This is an OLS model on log 1-, 5- and 22-day realized volatility, the
  standard academic benchmark.

| Model               | RMSE ↓    | MAE ↓     | R² ↑      | QLIKE ↓   |
| ------------------- | --------- | --------- | --------- | --------- |
| **LightGBM (ours)** | **0.490** | **0.378** | **0.447** | **0.512** |
| HAR-RV              | 0.514     | 0.398     | 0.390     | 0.565     |
| EWMA (RiskMetrics)  | 0.544     | 0.422     | 0.318     | 0.585     |
| Persistence         | 0.622     | 0.485     | 0.106     | 1.353     |

- **RMSE, MAE and R²** are measured on log annualized volatility.
- **QLIKE** (Patton 2011) scores _variance_ forecasts and is the standard robust loss for
  volatility. A log-scale forecast is a median, so it is converted with the lognormal correction.
  The correction's residual variance is estimated from **earlier folds only**, so it uses no
  future data.

**Year by year:**

| Baseline    | Test years LightGBM wins (of 17), RMSE | QLIKE |
| ----------- | -------------------------------------- | ----- |
| HAR-RV      | 15                                     | 16    |
| EWMA        | 17                                     | 16    |
| Persistence | 17                                     | 17    |

**Risk regime (3 classes):**

| Class  | Precision | Recall | F1    |
| ------ | --------- | ------ | ----- |
| LOW    | 0.536     | 0.370  | 0.438 |
| NORMAL | 0.357     | 0.617  | 0.452 |
| HIGH   | 0.592     | 0.363  | 0.450 |

- Overall: accuracy 0.447 and macro-F1 0.447. For comparison, HAR-RV's macro-F1 is 0.433, and
  chance is about 0.333.
- This classification is modest. The cut-offs are relative to each stock's own recent history,
  so many weeks sit close to a boundary.
- The full confusion matrix is in `ml/artifacts/metrics.json`, `ml/artifacts/plots/` and on
  `/model`.

**Leakage check:** retrained with the target shuffled, the model scores R² −0.084 on the 2026
test year. It learns nothing when there is nothing to learn.

**What the model relies on:** by share of split gain, the top features are the 1-month intraday
range (65%), past-quarter volatility (11%), the EWMA volatility trend (6%), and market weekly
and monthly volatility (3% each).

**Live tracking:** once a stored forecast's 5 trading days have passed, the nightly job fills in
`realized_vol` from bars it already has. `/model` then shows the live RMSE and regime hit rate.

## Portfolio risk

The positions' annualized dollar volatility is σ$ = sqrt(wᵀ D C D w). Here w is position
values, D is the diagonal of forecast volatilities, and C is the 66-day return correlation of the
held stocks, taken from the nightly snapshot in Redis (`risk:correlation`, 96 h TTL). The 1-day
95% VaR is 1.645 · σ$ / √252. Without a snapshot, C is all ones, which is the conservative worst
case, and the card says so.

## Operating it

| Env var            | Default               | Purpose                                                |
| ------------------ | --------------------- | ------------------------------------------------------ |
| `ML_ENABLED`       | `false`               | Master switch for every bean that calls the ML service |
| `ML_SERVICE_URL`   | `http://ml:8001`      | Base URL of the ML service                             |
| `ML_SHARED_SECRET` | (none)                | Sent as `X-ML-Key`; required by the service            |
| `ML_TIMEOUT_MS`    | `60000`               | Client timeout (Render's free tier may need to wake)   |
| `ML_RISK_CRON`     | `0 30 22 * * MON-FRI` | Nightly run, evaluated in UTC                          |

**Local setup:**

```bash
docker compose --profile ml up -d ml
ML_ENABLED=true ML_SERVICE_URL=http://localhost:8001 ML_SHARED_SECRET=<same as the service> ./start.sh
```

**Run immediately, as an admin:**

```bash
curl -X POST -H "Authorization: Bearer <token>" localhost:8080/api/admin/ml/risk-forecasts/run
```

**Retraining:** see `ml/README.md`. Commit the new `ml/artifacts/`, and bump `MODEL_VERSION` when
the features or parameters change. Forecasts are keyed by model version.

**Render:** the Blueprint has a `quantedge-ml` web service (free plan) and generates its
`ML_SHARED_SECRET`; the backend picks it up via `fromService`. Set `ML_SERVICE_URL` on the backend
to that service's URL.

QuantEdge is a simulated trading platform. These forecasts are model output for learning, not
investment advice.

# QuantEdge ML: 5-day volatility & risk forecaster

A LightGBM model that predicts each stock's realized volatility over the next 5 trading days.
It labels the forecast LOW / NORMAL / HIGH against the stock's own past year and explains it with
per-feature TreeSHAP contributions. There is no chat and no LLM: the output is numbers, classes
and attributions. The full design and the decisions behind it are in
[`docs/ml-risk-forecaster.md`](../docs/ml-risk-forecaster.md).

## Layout

| Path                         | What                                                                                        |
| ---------------------------- | ------------------------------------------------------------------------------------------- |
| `quantedge_ml/features.py`   | Feature engineering, shared by training and serving (no train/serve skew)                   |
| `training/fetch_history.py`  | One-off Twelve Data download: 20 seeded symbols + SPY, 21 API calls                         |
| `training/build_features.py` | Raw bars → labelled table `data/features.parquet`                                           |
| `training/train.py`          | Walk-forward training + baselines + metrics + plots → `artifacts/`                          |
| `quantedge_ml/backtest.py`   | Strategy backtest engine (signals, next-open fills, costs, metrics)                         |
| `app/main.py`                | FastAPI service (`/health`, `/v1/volatility/predict`, `/v1/model/card`, `/v1/backtest/run`) |
| `artifacts/`                 | The trained model, `meta.json`, `metrics.json` and `plots/` (committed)                     |

## Retrain

```bash
cd ml
py -3.11 -m venv .venv && .venv/Scripts/pip install -r requirements-dev.txt   # Windows
python -m training.fetch_history     # needs TWELVE_DATA_API_KEY (env or repo-root .env)
python -m training.build_features
python -m training.train             # prints the out-of-sample metrics table
python -m pytest -q tests
```

`data/` is gitignored, because it can be downloaded again. Commit `artifacts/` after retraining
and bump `MODEL_VERSION` in `training/train.py` when the features or parameters change.

## Run

```bash
docker compose --profile ml up ml          # or: ML_SHARED_SECRET=... uvicorn app.main:app --port 8001
```

All `/v1` endpoints require `X-ML-Key: $ML_SHARED_SECRET`. If the secret is unset, they return 503.

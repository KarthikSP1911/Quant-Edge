"""Walk-forward training and evaluation of the 5-day volatility forecaster.

For every test year Y, the model is trained only on rows dated before Y (minus an H-day embargo so
no training target overlaps the test year) and scored on Y. The same split scores three standard
baselines: persistence (last week's realized vol), EWMA (RiskMetrics) and HAR-RV (Corsi 2009).
All reported metrics come from these out-of-sample predictions. The model that ships is then
refit on every labelled row.

    python -m training.train
Writes ml/artifacts/{vol_lgbm.txt, meta.json, metrics.json, plots/*.png}.
"""

from __future__ import annotations

import json
from datetime import datetime, timezone

import lightgbm as lgb
import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402
from sklearn.linear_model import LinearRegression  # noqa: E402
from sklearn.metrics import (  # noqa: E402
    accuracy_score,
    confusion_matrix,
    f1_score,
    mean_absolute_error,
    mean_squared_error,
    precision_recall_fscore_support,
    r2_score,
)

from quantedge_ml.features import (  # noqa: E402
    FEATURE_LABELS,
    FEATURES,
    H,
    REGIME_NAMES,
    REGIME_QUANTILES,
    REGIME_WINDOW,
    regime_of,
)
from training.fetch_history import ML_DIR  # noqa: E402

MODEL_VERSION = "vol-lgbm-v1"
MIN_TRAIN_YEARS = 3
SEED = 42
PARAMS = dict(
    objective="regression",
    n_estimators=600,
    learning_rate=0.03,
    num_leaves=31,
    min_child_samples=200,
    subsample=0.8,
    subsample_freq=1,
    colsample_bytree=0.8,
    reg_lambda=1.0,
    random_state=SEED,
    verbose=-1,
)
HAR_COLS = ["rv_1", "rv_5", "rv_22"]
MODELS = ["lgbm", "har", "ewma", "naive"]
MODEL_LABELS = {
    "lgbm": "LightGBM (ours)",
    "har": "HAR-RV",
    "ewma": "EWMA (RiskMetrics)",
    "naive": "Persistence",
}

ART = ML_DIR / "artifacts"
PLOTS = ART / "plots"


def _log(x: pd.Series | pd.DataFrame):
    return np.log(np.clip(x, 1e-3, None))


def qlike(y_log: np.ndarray, p_log: np.ndarray) -> float:
    """QLIKE on variances (Patton 2011): robust to noise in the realized-vol proxy."""
    ratio = np.exp(2 * y_log) / np.exp(2 * p_log)
    return float(np.mean(ratio - np.log(ratio) - 1))


def regression_metrics(g: pd.DataFrame, model: str) -> dict:
    y, p = g["y"].to_numpy(), g[model].to_numpy()
    # A log-volatility forecast p is a median; the matching variance forecast is
    # exp(2p + 2*s2) (lognormal correction). s2 is estimated from earlier folds only (see
    # walk_forward). EWMA and persistence are already variance estimates and need no correction.
    s2 = g[f"{model}_s2"].to_numpy() if f"{model}_s2" in g else 0.0
    return {
        "rmse": float(np.sqrt(mean_squared_error(y, p))),
        "mae": float(mean_absolute_error(y, p)),
        "r2": float(r2_score(y, p)),
        "qlike": qlike(y, p + s2),
    }


def walk_forward(df: pd.DataFrame) -> tuple[pd.DataFrame, dict]:
    years = sorted(df["date"].dt.year.unique())
    first_test = years[0] + MIN_TRAIN_YEARS
    folds, sanity = [], {}
    past_resid: dict[str, list[np.ndarray]] = {"lgbm": [], "har": []}
    for year in [y for y in years if y >= first_test]:
        start = pd.Timestamp(f"{year}-01-01")
        tr = df[df["date"] < start - pd.offsets.BDay(H)]
        te = df[(df["date"] >= start) & (df["date"] < start + pd.DateOffset(years=1))]
        if te.empty:
            continue
        model = lgb.LGBMRegressor(**PARAMS).fit(tr[FEATURES], tr["y"])
        har = LinearRegression().fit(_log(tr[HAR_COLS]), tr["y"])
        out = te[["date", "symbol", "y", "regime_lo", "regime_hi"]].copy()
        out["lgbm"] = model.predict(te[FEATURES])
        out["har"] = har.predict(_log(te[HAR_COLS]))
        out["ewma"] = _log(te["ewma_vol"]).to_numpy()
        out["naive"] = _log(te["rv_5"]).to_numpy()
        out["fold"] = year
        in_sample = {"lgbm": tr["y"] - model.predict(tr[FEATURES]),
                     "har": tr["y"] - har.predict(_log(tr[HAR_COLS]))}
        for m in ("lgbm", "har"):
            # Residual variance from earlier out-of-sample folds only (in-sample for the first).
            prior = np.concatenate(past_resid[m]) if past_resid[m] else in_sample[m].to_numpy()
            out[f"{m}_s2"] = float(np.var(prior))
            past_resid[m].append((out["y"] - out[m]).to_numpy())
        folds.append(out)
        print(f"fold {year}: train {len(tr):>6} rows, test {len(te):>5} rows")
        last = (tr, te, model)

    # Leakage sanity check: with the target shuffled, the model must not predict anything.
    tr, te, _ = last
    shuffled = tr["y"].sample(frac=1.0, random_state=SEED).to_numpy()
    sm = lgb.LGBMRegressor(**PARAMS).fit(tr[FEATURES], shuffled)
    sanity["shuffled_target_r2"] = float(r2_score(te["y"], sm.predict(te[FEATURES])))
    sanity["shuffled_target_fold"] = int(te["date"].dt.year.iloc[0])
    return pd.concat(folds, ignore_index=True), sanity


def regime_metrics(oos: pd.DataFrame, col: str) -> dict:
    m = oos.dropna(subset=["regime_lo", "regime_hi"])
    yt = regime_of(np.exp(m["y"]), m["regime_lo"], m["regime_hi"])
    yp = regime_of(np.exp(m[col]), m["regime_lo"], m["regime_hi"])
    p, r, f, s = precision_recall_fscore_support(yt, yp, labels=[0, 1, 2], zero_division=0)
    return {
        "accuracy": float(accuracy_score(yt, yp)),
        "f1_macro": float(f1_score(yt, yp, average="macro")),
        "per_class": [
            {"label": REGIME_NAMES[i], "precision": float(p[i]), "recall": float(r[i]),
             "f1": float(f[i]), "support": int(s[i])}
            for i in range(3)
        ],
        "confusion": confusion_matrix(yt, yp, labels=[0, 1, 2]).tolist(),
        "n": int(len(m)),
    }


def plots(oos: pd.DataFrame, metrics: dict, importance: list[dict]) -> None:
    PLOTS.mkdir(parents=True, exist_ok=True)

    sample = oos.sample(n=min(4000, len(oos)), random_state=SEED)
    fig, ax = plt.subplots(figsize=(5.5, 5))
    ax.scatter(np.exp(sample["lgbm"]) * 100, np.exp(sample["y"]) * 100, s=4, alpha=0.3, color="#2563EB")
    lim = [0, np.percentile(np.exp(sample["y"]) * 100, 99)]
    ax.plot(lim, lim, color="#0F172A", lw=1)
    ax.set_xlim(lim), ax.set_ylim(lim)
    ax.set_xlabel("Predicted 5-day volatility (annualized %)")
    ax.set_ylabel("Realized 5-day volatility (annualized %)")
    ax.set_title("Out-of-sample: predicted vs realized")
    fig.tight_layout(), fig.savefig(PLOTS / "predicted_vs_realized.png", dpi=130), plt.close(fig)

    cm = np.array(metrics["regime"]["lgbm"]["confusion"])
    fig, ax = plt.subplots(figsize=(4.8, 4.2))
    ax.imshow(cm, cmap="Blues")
    for i in range(3):
        for j in range(3):
            ax.text(j, i, f"{cm[i, j]:,}", ha="center", va="center",
                    color="white" if cm[i, j] > cm.max() / 2 else "#0F172A")
    ax.set_xticks(range(3), REGIME_NAMES), ax.set_yticks(range(3), REGIME_NAMES)
    ax.set_xlabel("Predicted regime"), ax.set_ylabel("Actual regime")
    ax.set_title("Risk regime confusion matrix")
    fig.tight_layout(), fig.savefig(PLOTS / "confusion_matrix.png", dpi=130), plt.close(fig)

    fig, ax = plt.subplots(figsize=(6, 4.5))
    imp = importance[::-1]
    ax.barh([i["label"] for i in imp], [i["share"] * 100 for i in imp], color="#2563EB")
    ax.set_xlabel("Share of total gain (%)"), ax.set_title("Feature importance")
    fig.tight_layout(), fig.savefig(PLOTS / "feature_importance.png", dpi=130), plt.close(fig)

    fig, ax = plt.subplots(figsize=(7, 4))
    for name, color in [("lgbm", "#2563EB"), ("har", "#F59E0B"), ("ewma", "#16A34A"), ("naive", "#94A3B8")]:
        ax.plot([r["year"] for r in metrics["by_year"]], [r[name]["rmse"] for r in metrics["by_year"]],
                marker="o", ms=3, label=MODEL_LABELS[name], color=color)
    ax.set_ylabel("RMSE (log volatility)"), ax.set_title("Walk-forward error by test year")
    ax.legend(frameon=False)
    fig.tight_layout(), fig.savefig(PLOTS / "rmse_by_year.png", dpi=130), plt.close(fig)


def main() -> None:
    df = pd.read_parquet(ML_DIR / "data" / "features.parquet")
    df["date"] = pd.to_datetime(df["date"])
    df = df.dropna(subset=FEATURES + ["y"]).sort_values(["date", "symbol"]).reset_index(drop=True)
    print(f"{len(df)} labelled rows, {df['symbol'].nunique()} symbols, "
          f"{df['date'].min().date()} .. {df['date'].max().date()}")

    oos, sanity = walk_forward(df)
    metrics: dict = {
        "overall": {m: regression_metrics(oos, m) for m in MODELS},
        "by_year": [
            {"year": int(y), "n": int(len(g)),
             **{m: regression_metrics(g, m) for m in MODELS}}
            for y, g in oos.groupby("fold")
        ],
        "regime": {m: regime_metrics(oos, m) for m in ["lgbm", "har"]},
        "sanity": sanity,
        "oos_rows": int(len(oos)),
        "test_years": [int(oos["fold"].min()), int(oos["fold"].max())],
    }
    resid_std = float(np.std(oos["y"] - oos["lgbm"]))

    final = lgb.LGBMRegressor(**PARAMS).fit(df[FEATURES], df["y"])
    gain = final.booster_.feature_importance(importance_type="gain")
    importance = sorted(
        [{"feature": f, "label": FEATURE_LABELS[f], "share": float(g / gain.sum())}
         for f, g in zip(FEATURES, gain)],
        key=lambda x: -x["share"],
    )
    metrics["feature_importance"] = importance

    rng = np.random.default_rng(SEED)
    idx = rng.choice(len(oos), size=min(400, len(oos)), replace=False)
    metrics["scatter_sample"] = [
        {"predicted": round(float(np.exp(oos["lgbm"].iloc[i])), 4),
         "realized": round(float(np.exp(oos["y"].iloc[i])), 4)}
        for i in idx
    ]

    ART.mkdir(parents=True, exist_ok=True)
    final.booster_.save_model(str(ART / "vol_lgbm.txt"))
    meta = {
        "version": MODEL_VERSION,
        "trained_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "horizon_days": H,
        "features": FEATURES,
        "feature_labels": FEATURE_LABELS,
        "regime_quantiles": list(REGIME_QUANTILES),
        "regime_window": REGIME_WINDOW,
        "residual_std": resid_std,
        "train_rows": int(len(df)),
        "symbols": sorted(df["symbol"].unique().tolist()),
        "data_range": [str(df["date"].min().date()), str(df["date"].max().date())],
        "params": {k: v for k, v in PARAMS.items() if k != "verbose"},
    }
    (ART / "meta.json").write_text(json.dumps(meta, indent=2))
    (ART / "metrics.json").write_text(json.dumps(metrics, indent=2))
    plots(oos, metrics, importance)

    print("\nOut-of-sample (walk-forward) metrics, log annualized 5-day volatility:")
    for m in MODELS:
        o = metrics["overall"][m]
        print(f"  {MODEL_LABELS[m]:<20} RMSE {o['rmse']:.4f}  MAE {o['mae']:.4f}  "
              f"R2 {o['r2']:.4f}  QLIKE {o['qlike']:.4f}")
    for m in ["lgbm", "har"]:
        r = metrics["regime"][m]
        print(f"  regime {MODEL_LABELS[m]:<13} accuracy {r['accuracy']:.4f}  macro-F1 {r['f1_macro']:.4f}")
    print(f"  shuffled-target R2 (fold {sanity['shuffled_target_fold']}): {sanity['shuffled_target_r2']:.4f}")
    print(f"  residual std (log vol): {resid_std:.4f}")


if __name__ == "__main__":
    main()

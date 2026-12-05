"""Turns ml/data/raw/*.parquet into one labelled training table, ml/data/features.parquet.

    python -m training.build_features
"""

from __future__ import annotations

import pandas as pd

from quantedge_ml.features import add_features
from training.fetch_history import MARKET_SYMBOL, ML_DIR, RAW_DIR


def main() -> None:
    market = pd.read_parquet(RAW_DIR / f"{MARKET_SYMBOL}.parquet")
    frames = []
    for path in sorted(RAW_DIR.glob("*.parquet")):
        symbol = path.stem
        if symbol == MARKET_SYMBOL:
            continue
        f = add_features(pd.read_parquet(path), market, with_target=True)
        f.insert(0, "symbol", symbol)
        frames.append(f)
    out = pd.concat(frames, ignore_index=True)
    out.to_parquet(ML_DIR / "data" / "features.parquet", index=False)
    print(f"{len(out)} rows, {out['symbol'].nunique()} symbols -> data/features.parquet")


if __name__ == "__main__":
    main()

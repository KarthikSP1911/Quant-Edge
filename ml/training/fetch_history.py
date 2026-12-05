"""One-off download of daily OHLCV history from Twelve Data into ml/data/raw/{SYMBOL}.parquet.

Costs one API call per symbol (the default list is the 20 seeded companies plus SPY = 21 of the
free tier's 800/day). Calls are spaced to respect the free tier's 8 requests/minute. The API key
comes from the TWELVE_DATA_API_KEY environment variable, or from the repo-root .env file; it is
never printed.

    python -m training.fetch_history            # all default symbols
    python -m training.fetch_history AAPL SPY   # just these
"""

from __future__ import annotations

import os
import sys
import time
from pathlib import Path

import httpx
import pandas as pd

# Matches V6__seed_companies.sql, plus SPY as the market proxy.
DEFAULT_SYMBOLS = [
    "AAPL", "MSFT", "GOOGL", "AMZN", "NVDA", "META", "TSLA", "JPM", "V", "JNJ",
    "UNH", "XOM", "WMT", "PG", "DIS", "NFLX", "KO", "BAC", "PFE", "AMD", "SPY",
]
MARKET_SYMBOL = "SPY"
OUTPUT_SIZE = 5000
SECONDS_BETWEEN_CALLS = 8.5

ML_DIR = Path(__file__).resolve().parents[1]
RAW_DIR = ML_DIR / "data" / "raw"


def api_key() -> str:
    key = os.environ.get("TWELVE_DATA_API_KEY", "").strip()
    if key:
        return key
    env_file = ML_DIR.parent / ".env"
    if env_file.exists():
        for line in env_file.read_text(encoding="utf-8").splitlines():
            if line.startswith("TWELVE_DATA_API_KEY="):
                key = line.split("=", 1)[1].strip().strip('"').strip("'")
                if key:
                    return key
    sys.exit("TWELVE_DATA_API_KEY is not set (environment or repo-root .env)")


def fetch(client: httpx.Client, symbol: str, key: str) -> pd.DataFrame:
    resp = client.get(
        "https://api.twelvedata.com/time_series",
        params={"symbol": symbol, "interval": "1day", "outputsize": OUTPUT_SIZE, "apikey": key},
        timeout=60,
    )
    resp.raise_for_status()
    body = resp.json()
    if body.get("status") == "error":
        raise RuntimeError(f"{symbol}: {body.get('message')}")
    df = pd.DataFrame(body["values"]).rename(columns={"datetime": "date"})
    return df[["date", "open", "high", "low", "close", "volume"]]


def main(symbols: list[str]) -> None:
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    key = api_key()
    with httpx.Client() as client:
        for i, sym in enumerate(symbols):
            if i:
                time.sleep(SECONDS_BETWEEN_CALLS)
            try:
                df = fetch(client, sym, key)
            except Exception as exc:  # keep going; the message is redacted (URLs carry the key)
                print(f"FAILED {sym}: {str(exc).replace(key, '***')}")
                continue
            df.to_parquet(RAW_DIR / f"{sym}.parquet", index=False)
            print(f"{sym}: {len(df)} bars, {df['date'].min()} .. {df['date'].max()}")


if __name__ == "__main__":
    main(sys.argv[1:] or DEFAULT_SYMBOLS)

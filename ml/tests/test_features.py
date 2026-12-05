import numpy as np
import pandas as pd

from quantedge_ml.features import FEATURES, H, add_features


def test_features_never_use_future_bars(bars, market):
    """Changing every bar after day t must not change any feature on day t."""
    t = 300
    full = add_features(bars, market, with_target=False)
    tampered = bars.copy()
    tampered.loc[t + 1 :, ["open", "high", "low", "close"]] *= 3.0
    tampered.loc[t + 1 :, "volume"] *= 10
    changed = add_features(tampered, market, with_target=False)
    cols = FEATURES + ["regime_lo", "regime_hi"]
    pd.testing.assert_frame_equal(full.loc[:t, cols], changed.loc[:t, cols])


def test_target_is_realized_vol_of_next_h_days(bars, market):
    f = add_features(bars, market, with_target=True)
    # y on day t is the realized weekly vol that rv_5 reports H days later.
    np.testing.assert_allclose(f["y"].iloc[100:300].to_numpy(),
                               np.log(f["rv_5"].iloc[100 + H : 300 + H].to_numpy()), rtol=1e-10)
    assert f["y"].iloc[-H:].isna().all()


def test_serving_frame_has_no_target(bars, market):
    assert "y" not in add_features(bars, market, with_target=False).columns

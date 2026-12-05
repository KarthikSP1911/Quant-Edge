import pytest
from fastapi.testclient import TestClient

from conftest import make_bars

SECRET = "test-secret"


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("ML_SHARED_SECRET", SECRET)
    from app.main import app

    return TestClient(app)


def _body(n_bars: int = 300):
    def bars(seed):
        return make_bars(n_bars, seed).to_dict(orient="records")

    return {"market": bars(2), "series": [{"symbol": "AAA", "bars": bars(1)},
                                          {"symbol": "SHORT", "bars": bars(3)[:50]}]}


def test_health_needs_no_key(client):
    assert client.get("/health").json()["status"] == "UP"


def test_predict_rejects_missing_or_wrong_key(client):
    assert client.post("/v1/volatility/predict", json=_body()).status_code == 401
    r = client.post("/v1/volatility/predict", json=_body(), headers={"X-ML-Key": "nope"})
    assert r.status_code == 401


def test_predict_refuses_when_secret_unset(client, monkeypatch):
    monkeypatch.delenv("ML_SHARED_SECRET")
    r = client.post("/v1/volatility/predict", json=_body(), headers={"X-ML-Key": SECRET})
    assert r.status_code == 503


def test_predict_contract(client):
    r = client.post("/v1/volatility/predict", json=_body(), headers={"X-ML-Key": SECRET})
    assert r.status_code == 200
    body = r.json()
    assert body["skipped"] == ["SHORT"]  # too little history
    (f,) = body["forecasts"]
    assert f["symbol"] == "AAA"
    assert f["regime"] in {"LOW", "NORMAL", "HIGH"}
    assert 0 < f["predictedVol"] < 5
    assert abs(f["probLow"] + f["probNormal"] + f["probHigh"] - 1) < 1e-3
    assert 0 < f["regimeLo"] < f["regimeHi"] and f["horizonDays"] == 5
    assert len(f["drivers"]) == 3 and all(d["label"] for d in f["drivers"])


def test_model_card(client):
    card = client.get("/v1/model/card", headers={"X-ML-Key": SECRET}).json()
    assert card["meta"]["version"] == "vol-lgbm-v1"
    assert {"lgbm", "har", "ewma", "naive"} <= card["metrics"]["overall"].keys()

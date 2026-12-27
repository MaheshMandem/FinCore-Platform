from fastapi.testclient import TestClient

from risk_recon.main import app, fraud_engine

client = TestClient(app)


def test_normal_transaction_is_approved_with_explanation():
    res = client.post("/api/v1/risk/score", json={
        "account_id": "acc-normal-1",
        "beneficiary_iban": "IN99HDFC0001",
        "amount": 500.0,
        "currency": "INR",
    })
    assert res.status_code == 200
    data = res.json()
    assert data["decision"] == "APPROVE"
    assert len(data["reasons"]) >= 1


def test_watchlist_and_velocity_burst_block_transactions():
    watchlist = client.post("/api/v1/risk/score", json={
        "account_id": "acc-watch-1",
        "beneficiary_iban": "RISK-9999",
        "amount": 200.0,
        "currency": "INR",
    })
    assert watchlist.status_code == 200
    assert watchlist.json()["decision"] == "BLOCK"
    assert any("watchlist" in r.lower() for r in watchlist.json()["reasons"])

    # Velocity burst: >5 txns in 60s for the same account
    decisions = []
    for i in range(6):
        r = client.post("/api/v1/risk/score", json={
            "account_id": "acc-burst-1",
            "beneficiary_iban": "IN99SBI0001",
            "amount": 150.0,
            "currency": "INR",
        })
        decisions.append(r.json()["decision"])
    assert decisions[-1] == "BLOCK"


def test_high_value_triggers_manual_review_and_compliance_approval():
    res = client.post("/api/v1/risk/score", json={
        "account_id": "acc-hv-1",
        "beneficiary_iban": "IN99ICICI0001",
        "amount": 30000.0,
        "currency": "INR",
    })
    data = res.json()
    assert data["decision"] == "MANUAL_REVIEW"
    review_id = data["review_id"]
    assert review_id is not None

    pending = client.get("/api/v1/risk/reviews?status=PENDING_REVIEW").json()
    assert any(item["review_id"] == review_id for item in pending)

    decided = client.post(f"/api/v1/risk/reviews/{review_id}/decision", json={
        "approved": True,
        "reviewer": "compliance-officer-1",
        "notes": "Verified invoice",
    })
    assert decided.status_code == 200
    assert decided.json()["status"] == "APPROVED"


def test_t1_reconciliation_detects_mismatches_and_missing_items():
    sample = client.get("/api/v1/recon/sample").json()
    res = client.post("/api/v1/recon/run", json=sample)
    assert res.status_code == 200
    report = res.json()
    assert report["matched_count"] == 1
    assert report["discrepancy_count"] == 3
    assert report["balanced"] is False

    statuses = {item["reference_id"]: item["status"] for item in report["items"]}
    assert statuses["TXN-1001"] == "MATCHED"
    assert statuses["TXN-1002"] == "AMOUNT_MISMATCH"
    assert statuses["TXN-1003"] == "MISSING_IN_BANK"
    assert statuses["TXN-1004"] == "MISSING_IN_LEDGER"


def test_prometheus_metrics_endpoint():
    res = client.get("/metrics")
    assert res.status_code == 200
    assert "fincore_risk_evaluations_total" in res.text
    assert fraud_engine.total_evaluations >= 1

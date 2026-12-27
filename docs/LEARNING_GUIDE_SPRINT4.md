# FinCore Ultra-Easy Learning Guide (Sprint 4)

In Sprint 4 you added **`risk-recon-service` (`:8083`)** in **Python (FastAPI + scikit-learn)** — handling real-time **Fraud Detection** and end-of-day **T+1 Settlement Reconciliation**.

---

## Lesson 1: Rule Engine vs. Machine Learning (Why Banks Use BOTH)

| Layer | How It Works | Speed | Best For |
| :--- | :--- | :--- | :--- |
| **1. Deterministic Rules** | Velocity > 5 txns/60s, watchlist `RISK-` prefix | **< 2 ms** | Known fraud patterns, regulatory sanctions |
| **2. ML Anomaly Model** | `LogisticRegression` scoring amount + velocity + cross-border + odd hour | **~2–5 ms** | Subtle multi-factor anomalies rules miss |
| **3. Human-in-the-Loop** | Medium-risk (`0.45–0.85`) pauses in `MANUAL_REVIEW` | Async | Avoiding false-positive blocks on good VIP customers |

> **Code to read:** [`fraud_engine.py`](../risk-recon-service/risk_recon/fraud_engine.py) — notice how it returns **`reasons[]`** alongside `risk_score` so compliance officers know *why* a payment was flagged (Explainable AI).

---

## Lesson 2: T+1 Settlement Reconciliation (Catching the Missing ₹100)

At the end of the business day (`T+1`), partner clearing banks send a settlement file.
[`recon_engine.py`](../risk-recon-service/risk_recon/recon_engine.py) compares every internal ledger payout against the bank file and flags 4 exact buckets:
- `MATCHED` — Both sides agree to the exact paisa.
- `AMOUNT_MISMATCH` — e.g., Bank deducted an unexpected ₹100 fee.
- `MISSING_IN_BANK` — Ledger thinks we paid, bank has no record!
- `MISSING_IN_LEDGER` — Bank settled money our ledger didn't record!

---

## 5 Sprint 4 Interview Answers (Backed by Your Code)

1. **"Why combine rules with ML instead of pure ML for fraud?"**
   > *"Rules handle hard regulatory blocks and velocity bursts deterministically in <2ms, while ML scores correlated behavioral signals (`amount`, `velocity`, `cross_border`, `odd_hour`). Together they reduce false positives."*
2. **"How do you avoid blocking legitimate high-value customers?"**
   > *"We use 3 bands: `APPROVE`, `MANUAL_REVIEW` (pauses funds in `ESCROW` under `PENDING_REVIEW` until a compliance officer decides), and `BLOCK`."*
3. **"Why is explainability mandatory in banking ML?"**
   > *"Compliance officers and regulators require clear reasons (`reasons[]`) for rejecting a customer's payment rather than an opaque black-box score."*
4. **"How does T+1 reconciliation prevent silent financial drift?"**
   > *"A batch job compares internal ledger references against external settlement files and surfaces `AMOUNT_MISMATCH`, `MISSING_IN_BANK`, and `MISSING_IN_LEDGER` with net discrepancy totals."*
5. **"Why write `risk-recon-service` in Python?"**
   > *"Polyglot architecture: Java/Spring Boot handles strict ACID ledger & payment concurrency, while Python/FastAPI + scikit-learn powers ML scoring and batch reconciliation cleanly over REST/Kafka."*

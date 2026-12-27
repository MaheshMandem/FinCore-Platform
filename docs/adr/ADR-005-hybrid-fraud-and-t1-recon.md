# ADR-005: Hybrid Velocity Rules + Explainable ML + T+1 Reconciliation

- **Status:** Accepted
- **Files:** `fraud_engine.py`, `recon_engine.py`, `main.py`

## Context
Pure rule engines miss correlated behavioral fraud; opaque black-box ML models fail regulatory explainability and create costly false-positive blocks.

## Decision
1. Isolate fraud scoring and T+1 batch reconciliation in Python (`risk-recon-service` `:8083`).
2. Layer fast deterministic rules (60s velocity burst, `RISK-` watchlist) before a `scikit-learn` `LogisticRegression` model returning `reasons[]`.
3. Route medium-risk scores to `MANUAL_REVIEW` (`PENDING_REVIEW` Saga state holding funds safely in Escrow) instead of hard-blocking legitimate VIPs.
4. Run T+1 reconciliation comparing ledger references vs external bank files (`MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_BANK`, `MISSING_IN_LEDGER`).

## Consequences
- Sub-5ms scoring with human-readable compliance explanations and zero silent end-of-day drift.

"""Hybrid Fraud & Risk Engine combining fast velocity rules with an explainable scikit-learn model."""

from __future__ import annotations

import math
import threading
import time
import uuid
from collections import defaultdict, deque
from dataclasses import dataclass, field
from typing import Dict, List, Optional

import numpy as np
from sklearn.linear_model import LogisticRegression


@dataclass
class ReviewTicket:
    review_id: str
    account_id: str
    beneficiary_iban: str
    amount: float
    currency: str
    risk_score: float
    reasons: List[str]
    status: str = "PENDING_REVIEW"
    reviewed_by: Optional[str] = None
    notes: Optional[str] = None
    created_at: float = field(default_factory=time.time)


class FraudEngine:
    """Combines sub-5ms rule checks with a LogisticRegression anomaly classifier and review queue."""

    FEATURE_NAMES = [
        "log_amount",
        "velocity_60s",
        "cross_border",
        "odd_hour",
    ]

    def __init__(self, velocity_limit: int = 5) -> None:
        self.velocity_limit = velocity_limit
        self._lock = threading.Lock()
        self._recent_txns: Dict[str, deque[float]] = defaultdict(deque)
        self._reviews: Dict[str, ReviewTicket] = {}
        self.total_evaluations = 0
        self.total_blocks = 0
        self.total_reviews = 0
        self._model = self._train_baseline_model()

    def _train_baseline_model(self) -> LogisticRegression:
        # Synthetic training matrix: [log_amount, velocity_60s, cross_border, odd_hour]
        rng = np.random.default_rng(42)
        n_samples = 400
        legit = np.column_stack([
            rng.normal(6.5, 1.2, n_samples // 2),     # ~₹650 - ₹5k
            rng.integers(1, 3, n_samples // 2),
            rng.binomial(1, 0.1, n_samples // 2),
            rng.binomial(1, 0.1, n_samples // 2),
        ])
        fraud = np.column_stack([
            rng.normal(10.5, 0.8, n_samples // 2),    # ~₹35k+
            rng.integers(4, 9, n_samples // 2),
            rng.binomial(1, 0.85, n_samples // 2),
            rng.binomial(1, 0.75, n_samples // 2),
        ])
        X = np.vstack([legit, fraud])
        y = np.array([0] * (n_samples // 2) + [1] * (n_samples // 2))
        model = LogisticRegression(random_state=42)
        model.fit(X, y)
        return model

    def _record_and_count_velocity(self, account_id: str, now: float) -> int:
        cutoff = now - 60.0
        q = self._recent_txns[account_id]
        while q and q[0] < cutoff:
            q.popleft()
        q.append(now)
        return len(q)

    def evaluate(
        self,
        account_id: str,
        beneficiary_iban: str,
        amount: float,
        currency: str,
        is_cross_border: bool = False,
        is_odd_hour: bool = False,
    ) -> dict:
        now = time.time()
        reasons: List[str] = []

        with self._lock:
            self.total_evaluations += 1
            velocity = self._record_and_count_velocity(account_id, now)

        features = np.array([[
            math.log1p(max(amount, 0.0)),
            float(velocity),
            1.0 if is_cross_border else 0.0,
            1.0 if is_odd_hour else 0.0,
        ]])
        ml_prob = float(self._model.predict_proba(features)[0][1])

        # Compute per-feature contributions for human-readable explainability
        coefs = self._model.coef_[0]
        contribs = features[0] * coefs
        if contribs[0] > 2.5 or amount >= 25000:
            reasons.append(f"High transaction amount ({amount:.2f} {currency})")
        if velocity > self.velocity_limit:
            reasons.append(f"Velocity limit exceeded ({velocity} txns in 60s > {self.velocity_limit})")
        elif velocity >= 4:
            reasons.append(f"Elevated 60s transaction velocity ({velocity})")
        if is_cross_border:
            reasons.append("Cross-border payout corridor")
        if is_odd_hour:
            reasons.append("Off-hours transaction window")

        # Hard deterministic compliance & velocity rules run before ML thresholds
        iban_upper = beneficiary_iban.strip().upper()
        if iban_upper.startswith("RISK-"):
            reasons.insert(0, "Beneficiary IBAN matched internal watchlist prefix (RISK-)")
            decision = "BLOCK"
            risk_score = 0.99
        elif velocity > self.velocity_limit or amount >= 100000 or ml_prob >= 0.85:
            decision = "BLOCK"
            risk_score = max(ml_prob, 0.90)
        elif ml_prob >= 0.45 or amount >= 25000:
            decision = "MANUAL_REVIEW"
            risk_score = max(ml_prob, 0.55)
        else:
            decision = "APPROVE"
            risk_score = ml_prob
            if not reasons:
                reasons.append("Within normal behavioral baseline")

        review_id: Optional[str] = None
        with self._lock:
            if decision == "BLOCK":
                self.total_blocks += 1
            elif decision == "MANUAL_REVIEW":
                self.total_reviews += 1
                review_id = str(uuid.uuid4())
                self._reviews[review_id] = ReviewTicket(
                    review_id=review_id,
                    account_id=account_id,
                    beneficiary_iban=beneficiary_iban,
                    amount=amount,
                    currency=currency,
                    risk_score=round(risk_score, 4),
                    reasons=reasons,
                )

        return {
            "decision": decision,
            "risk_score": round(risk_score, 4),
            "ml_probability": round(ml_prob, 4),
            "velocity_60s": velocity,
            "reasons": reasons,
            "review_id": review_id,
        }

    def list_reviews(self, status_filter: Optional[str] = None) -> List[ReviewTicket]:
        with self._lock:
            tickets = list(self._reviews.values())
        if status_filter:
            tickets = [t for t in tickets if t.status == status_filter]
        return sorted(tickets, key=lambda t: t.created_at, reverse=True)

    def decide_review(self, review_id: str, approved: bool, reviewer: str, notes: str) -> Optional[ReviewTicket]:
        with self._lock:
            ticket = self._reviews.get(review_id)
            if ticket is None:
                return None
            ticket.status = "APPROVED" if approved else "REJECTED"
            ticket.reviewed_by = reviewer
            ticket.notes = notes
            return ticket

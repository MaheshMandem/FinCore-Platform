"""FastAPI entrypoint for FinCore Fraud Scoring, Human Review Queue, and T+1 Reconciliation."""

from __future__ import annotations

from dataclasses import asdict
from typing import List, Optional

from fastapi import FastAPI, HTTPException, Response
from pydantic import BaseModel, Field

from risk_recon.fraud_engine import FraudEngine
from risk_recon.recon_engine import ReconEngine, ReconRecord

app = FastAPI(
    title="FinCore Risk, Fraud & Reconciliation Service",
    version="1.0.0",
    description="Real-time hybrid velocity + ML fraud scoring, compliance review queue, and T+1 settlement reconciliation",
)

fraud_engine = FraudEngine(velocity_limit=5)
recon_engine = ReconEngine()


class RiskScoreRequest(BaseModel):
    account_id: str = Field(..., min_length=1)
    beneficiary_iban: str = Field(..., min_length=1)
    amount: float = Field(..., gt=0)
    currency: str = Field(default="INR", pattern="^(INR|USD)$")
    is_cross_border: bool = False
    is_odd_hour: bool = False


class ReviewDecisionRequest(BaseModel):
    approved: bool
    reviewer: str = Field(default="compliance-officer", min_length=1)
    notes: str = Field(default="Reviewed manually")


class ReconRecordPayload(BaseModel):
    reference_id: str = Field(..., min_length=1)
    amount: float = Field(..., ge=0)
    currency: str = Field(default="INR")


class ReconRunRequest(BaseModel):
    ledger_records: List[ReconRecordPayload]
    bank_records: List[ReconRecordPayload]


@app.get("/health")
def health() -> dict:
    return {"status": "UP", "service": "risk-recon-service"}


@app.get("/metrics")
def prometheus_metrics() -> Response:
    body = "\n".join([
        "# HELP fincore_risk_evaluations_total Total fraud evaluations performed",
        "# TYPE fincore_risk_evaluations_total counter",
        f"fincore_risk_evaluations_total {fraud_engine.total_evaluations}",
        "# HELP fincore_risk_blocks_total Total transactions blocked by fraud engine",
        "# TYPE fincore_risk_blocks_total counter",
        f"fincore_risk_blocks_total {fraud_engine.total_blocks}",
        "# HELP fincore_recon_runs_total Total T+1 reconciliation batches run",
        "# TYPE fincore_recon_runs_total counter",
        f"fincore_recon_runs_total {recon_engine.total_runs}",
        "# HELP fincore_recon_discrepancies_total Total reconciliation discrepancies detected",
        "# TYPE fincore_recon_discrepancies_total counter",
        f"fincore_recon_discrepancies_total {recon_engine.total_discrepancies}",
        "",
    ])
    return Response(content=body, media_type="text/plain; version=0.0.4")


@app.post("/api/v1/risk/score")
def score_transaction(req: RiskScoreRequest) -> dict:
    return fraud_engine.evaluate(
        account_id=req.account_id,
        beneficiary_iban=req.beneficiary_iban,
        amount=req.amount,
        currency=req.currency,
        is_cross_border=req.is_cross_border,
        is_odd_hour=req.is_odd_hour,
    )


@app.get("/api/v1/risk/reviews")
def list_reviews(status: Optional[str] = None) -> list:
    return [asdict(t) for t in fraud_engine.list_reviews(status)]


@app.post("/api/v1/risk/reviews/{review_id}/decision")
def decide_review(review_id: str, req: ReviewDecisionRequest) -> dict:
    ticket = fraud_engine.decide_review(review_id, req.approved, req.reviewer, req.notes)
    if ticket is None:
        raise HTTPException(status_code=404, detail=f"Review ticket not found: {review_id}")
    return asdict(ticket)


@app.get("/api/v1/recon/sample")
def get_sample_recon_batch() -> dict:
    return recon_engine.sample_batch()


@app.post("/api/v1/recon/run")
def run_reconciliation(req: ReconRunRequest) -> dict:
    ledger = [ReconRecord(r.reference_id, r.amount, r.currency) for r in req.ledger_records]
    bank = [ReconRecord(r.reference_id, r.amount, r.currency) for r in req.bank_records]
    return recon_engine.reconcile(ledger, bank)

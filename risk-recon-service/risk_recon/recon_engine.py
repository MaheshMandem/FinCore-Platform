"""T+1 Settlement Reconciliation Engine matching internal ledger rows against external bank files."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Dict, List


@dataclass
class ReconRecord:
    reference_id: str
    amount: float
    currency: str


class ReconEngine:
    """Detects MATCHED, AMOUNT_MISMATCH, MISSING_IN_BANK, and MISSING_IN_LEDGER entries."""

    def __init__(self) -> None:
        self.total_runs = 0
        self.total_discrepancies = 0

    def reconcile(self, ledger_records: List[ReconRecord], bank_records: List[ReconRecord]) -> dict:
        ledger_map: Dict[str, ReconRecord] = {r.reference_id: r for r in ledger_records}
        bank_map: Dict[str, ReconRecord] = {r.reference_id: r for r in bank_records}

        all_refs = sorted(set(ledger_map.keys()) | set(bank_map.keys()))
        items = []
        matched = 0
        discrepancies = 0
        net_diff = 0.0

        for ref in all_refs:
            l_rec = ledger_map.get(ref)
            b_rec = bank_map.get(ref)

            if l_rec and b_rec:
                diff = round(l_rec.amount - b_rec.amount, 4)
                if abs(diff) < 0.0001 and l_rec.currency == b_rec.currency:
                    status = "MATCHED"
                    matched += 1
                else:
                    status = "AMOUNT_MISMATCH"
                    discrepancies += 1
                    net_diff += diff
                items.append({
                    "reference_id": ref,
                    "status": status,
                    "ledger_amount": l_rec.amount,
                    "bank_amount": b_rec.amount,
                    "difference": diff,
                    "currency": l_rec.currency,
                })
            elif l_rec and not b_rec:
                discrepancies += 1
                net_diff += l_rec.amount
                items.append({
                    "reference_id": ref,
                    "status": "MISSING_IN_BANK",
                    "ledger_amount": l_rec.amount,
                    "bank_amount": 0.0,
                    "difference": l_rec.amount,
                    "currency": l_rec.currency,
                })
            else:
                assert b_rec is not None
                discrepancies += 1
                net_diff -= b_rec.amount
                items.append({
                    "reference_id": ref,
                    "status": "MISSING_IN_LEDGER",
                    "ledger_amount": 0.0,
                    "bank_amount": b_rec.amount,
                    "difference": -b_rec.amount,
                    "currency": b_rec.currency,
                })

        self.total_runs += 1
        self.total_discrepancies += discrepancies

        return {
            "total_checked": len(all_refs),
            "matched_count": matched,
            "discrepancy_count": discrepancies,
            "net_discrepancy_amount": round(net_diff, 4),
            "balanced": discrepancies == 0,
            "items": items,
        }

    @staticmethod
    def sample_batch() -> dict:
        ledger = [
            ReconRecord("TXN-1001", 1500.00, "INR"),
            ReconRecord("TXN-1002", 2400.00, "INR"),
            ReconRecord("TXN-1003", 900.00, "INR"),
        ]
        bank = [
            ReconRecord("TXN-1001", 1500.00, "INR"),
            ReconRecord("TXN-1002", 2300.00, "INR"),   # Deliberate ₹100 bank fee mismatch
            ReconRecord("TXN-1004", 500.00, "INR"),    # Unmatched bank credit
        ]
        return {
            "ledger_records": [r.__dict__ for r in ledger],
            "bank_records": [r.__dict__ for r in bank],
        }

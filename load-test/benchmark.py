"""Zero-extra-install Python load benchmark for FinCore (measures real TPS, p50/p95/p99, and ledger audit)."""

from __future__ import annotations

import statistics
import time
import uuid
from concurrent.futures import ThreadPoolExecutor

import httpx

BASE_URL = "http://localhost:8080"


def run_benchmark(total_requests: int = 100, concurrency: int = 20) -> None:
    with httpx.Client(base_url=BASE_URL, timeout=10.0) as client:
        alice = client.post("/api/v1/accounts", json={"ownerName": "Bench Alice", "currency": "INR"}).json()["id"]
        bob = client.post("/api/v1/accounts", json={"ownerName": "Bench Bob", "currency": "INR"}).json()["id"]
        client.post(
            "/api/v1/transactions/deposit",
            headers={"Idempotency-Key": f"bench-seed-{uuid.uuid4()}"},
            json={"accountId": alice, "amount": 500000.0, "description": "Benchmark seed"},
        ).raise_for_status()

    latencies_ms: list[float] = []
    errors = 0

    def one_transfer(i: int) -> float:
        start = time.perf_counter()
        with httpx.Client(base_url=BASE_URL, timeout=10.0) as c:
            res = c.post(
                "/api/v1/transactions/transfer",
                headers={"Idempotency-Key": f"bench-tx-{i}-{uuid.uuid4()}"},
                json={"fromAccountId": alice, "toAccountId": bob, "amount": 1.0, "description": "bench"},
            )
            res.raise_for_status()
        return (time.perf_counter() - start) * 1000.0

    wall_start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=concurrency) as pool:
        for fut in [pool.submit(one_transfer, i) for i in range(total_requests)]:
            try:
                latencies_ms.append(fut.result())
            except Exception:
                errors += 1
    wall_elapsed = time.perf_counter() - wall_start

    latencies_ms.sort()
    p50 = statistics.median(latencies_ms) if latencies_ms else 0.0
    p95 = latencies_ms[int(0.95 * len(latencies_ms)) - 1] if latencies_ms else 0.0
    p99 = latencies_ms[int(0.99 * len(latencies_ms)) - 1] if latencies_ms else 0.0
    tps = len(latencies_ms) / wall_elapsed if wall_elapsed > 0 else 0.0

    with httpx.Client(base_url=BASE_URL, timeout=10.0) as client:
        audit = client.get("/api/v1/ledger/audit-check").json()

    print(f"Requests: {total_requests} | Concurrency: {concurrency} | Errors: {errors}")
    print(f"Throughput: {tps:.1f} TPS | p50: {p50:.1f} ms | p95: {p95:.1f} ms | p99: {p99:.1f} ms")
    print(f"Audit Balanced: doubleEntry={audit['doubleEntryBalanced']}, equation={audit['accountingEquationBalanced']}")


if __name__ == "__main__":
    run_benchmark()

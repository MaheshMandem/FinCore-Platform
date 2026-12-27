# FinCore Ultra-Easy Learning Guide (Sprint 5)

In Sprint 5 you added **Production Observability, Load Benchmarking, and Automated CI/CD** across all 4 FinCore services.

---

## Lesson 1: The 4 Golden Signals (What SREs & Banks Monitor)

1. **Latency:** How fast requests finish — always measure **p95 / p99**, never averages (1 slow DB lock hides inside an average!).
2. **Traffic:** Requests per second (`rate(http_server_requests_seconds_count[1m])`).
3. **Errors:** `5xx` rate, failed Sagas, and `fincore_risk_blocks_total`.
4. **Saturation:** JVM heap usage, HikariCP DB connection pool wait, and Circuit Breaker `OPEN` state.

---

## Lesson 2: Pull-Based Prometheus Metrics

- All 3 Java services expose `/actuator/prometheus` via **Micrometer**.
- `risk-recon-service` (`:8083`) exposes `/metrics` in Prometheus text format.
- [`observability/prometheus.yml`](../observability/prometheus.yml) scrapes all 4 services every 5 seconds, and [`fincore-overview.json`](../observability/grafana/dashboards/fincore-overview.json) visualizes them in Grafana.

---

## Lesson 3: Proving Performance Under Load (`benchmark.py` & `k6`)

Running [`load-test/benchmark.py`](../load-test/benchmark.py) (or `k6 run load-test/k6-transfer-benchmark.js`) fires concurrent transfers and then automatically hits `/api/v1/ledger/audit-check` to prove **zero financial drift under load**.

---

## 5 Sprint 5 Interview Answers (Backed by Your Code)

1. **"Why measure p99 latency instead of average latency in payments?"**
   > *"Averages hide tail latency spikes caused by DB lock contention or GC pauses. We track `histogram_quantile(0.95/0.99, ...)` in Prometheus (`fincore-overview.json`) and verify it with `benchmark.py`."*
2. **"How do you monitor a Circuit Breaker in production?"**
   > *"Spring Boot Actuator + Micrometer automatically export `resilience4j_circuitbreaker_state` to `/actuator/prometheus`, alerting SREs the moment `bankRail` trips `OPEN`."*
3. **"How do you correlate logs across 4 microservices?"**
   > *"`api-gateway` assigns/forwards `X-Trace-Id` on every request, propagating it through downstream headers and immutable `audit_logs`."*
4. **"What does your CI pipeline verify on every commit?"**
   > *[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) builds with Java 17 (`mvn test` — concurrency, `@EmbeddedKafka` Outbox/DLQ, KYC/Loan invariants, Gateway RBAC/rate-limit) and runs Python `pytest` for Fraud & T+1 Recon.*
5. **"How do you verify a load test didn't corrupt money?"**
   > *"`benchmark.py` asserts `/api/v1/ledger/audit-check` reports `doubleEntryBalanced == true` and `accountingEquationBalanced == true` immediately after concurrent load."*

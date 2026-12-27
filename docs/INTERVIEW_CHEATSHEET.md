# FinCore Interview Mastery Cheatsheet

Use this sheet right before technical interviews at **JPMorgan Chase, Goldman Sachs, Stripe, Razorpay, HSBC, or Citi**.

---

## 1. Your 60-Second Project Pitch
> *"I built **FinCore**, a 4-service enterprise banking & payment platform in **Java 17, Spring Boot, Oracle SQL, Kafka, Redis, and Python FastAPI**. It models wallets, escrow holds, and loans on one immutable double-entry ledger, prevents concurrent transfer deadlocks via deterministic lock ordering, guarantees idempotent retries, recovers from partner bank outages using Escrow Sagas + Resilience4j Circuit Breakers, secures traffic via a JWT/RBAC/Rate-Limited Gateway, and scores fraud in real time with explainable ML plus T+1 reconciliation."*

---

## 2. Company-Specific Deep-Dive Map

| Target Company | What They Grill Most | Point Directly To |
| :--- | :--- | :--- |
| **JPMorgan / HSBC / Citi** | Oracle SQL ACID transactions, deadlocks, double-entry accounting, KYC & audit trails | `TransferService.java` (`minId -> maxId` lock order), `AccountRepository.findByIdForUpdate`, `V1`–`V4` Flyway SQL, `AuditService.java`, `TransferServiceIntegrationTest` (50-thread proof) |
| **Stripe / Razorpay / PayPal** | Idempotency keys, webhook/rail failures, Saga compensation, rate limiting, API ergonomics | `PaymentSagaService.java` (`-RESERVE`/`-SETTLE`/`-COMPENSATE`), `MockBankRailClient.java` (Resilience4j CB), `RedisRateLimiter.java`, `OutboxPublisher.java` |
| **Goldman Sachs** | Concurrency correctness, low-latency failure isolation, observability, p99 metrics | 50-thread `CountDownLatch` test, Resilience4j bulkhead/circuit breaker, Prometheus `/actuator/prometheus`, `load-test/benchmark.py` |
| **FinTech / Risk Teams** | Fraud rules vs ML, false positives, explainability, T+1 settlement reconciliation | `fraud_engine.py` (`APPROVE`/`MANUAL_REVIEW`/`BLOCK` + `reasons[]`), `recon_engine.py` (`AMOUNT_MISMATCH`, `MISSING_IN_BANK`) |

---

## 3. Resume Bullet Points (Copy-Paste Ready)
- Architected **FinCore**, a 4-microservice banking platform (**Java 17, Spring Boot, Oracle SQL, Apache Kafka, Redis, Python FastAPI**) unifying wallets, loans, and escrow holds on an immutable double-entry ledger (`Debits == Credits`, `Assets == Liabilities`).
- Eliminated concurrent transfer race conditions and deadlocks using pessimistic row locks (`SELECT FOR UPDATE`) with deterministic account-ID ordering, verified via a 50-thread bidirectional JUnit stress test.
- Engineered fault-tolerant interbank payment Sagas using the **Transactional Outbox** pattern (`Kafka` + `.DLT` Dead-Letter replay), **Resilience4j** Circuit Breakers, and two-layer **Idempotency-Key** protection.
- Built a secured **API Gateway** (stateless HS256 JWT, RBAC, Redis rate limiting, `X-Trace-Id` correlation) and a Python **FastAPI + scikit-learn** fraud scoring & T+1 settlement reconciliation service with Prometheus/Grafana metrics and GitHub Actions CI.

---

## 4. 3-Minute Live Demo Script (`.\fincore.ps1 start` + `.\demo.ps1`)
1. Run `.\fincore.ps1 start` (launches all 4 services on `:8080`, `:8081`, `:8082`, `:8083`).
2. Run `.\demo.ps1` — in 5 seconds it executes a complete banking lifecycle **through the secured API Gateway (`:8082`)**:
   - Mints `CUSTOMER`, `COMPLIANCE_OFFICER`, and `ADMIN` JWTs.
   - Registers a customer (masked PAN `ABCD****4F`) & approves KYC.
   - Opens wallets, disburses a ₹10,000 loan, transfers ₹300, and replays an `Idempotency-Key` (`idempotentReplay: true`).
   - Triggers a `RISK-999` fraud block, runs T+1 reconciliation, and confirms `/api/v1/ledger/audit-check` is **100% balanced**.

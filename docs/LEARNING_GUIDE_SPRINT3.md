# FinCore Ultra-Easy Learning Guide (Sprint 3)

In Sprint 3 you added **Security (`api-gateway` on `:8082`)**, **Customer Onboarding & KYC**, **Loans on the Double-Entry Ledger**, and an **Immutable Regulatory Audit Trail**.

---

## Lesson 1: Why Loans Live on the Exact Same Double-Entry Ledger

Many beginners build a separate `loans` balance table and forget how it ties to bank money.
In real banking:
- **Customer Wallet** = **Liability** (the bank owes Alice this money).
- **Loan Receivable Book (`LOAN-BOOK-INR-0001`)** = **Asset** (Alice owes the bank this money).

When the bank disburses a **₹10,000 loan** to Alice:
- `DEBIT` `LOAN-BOOK-INR-0001` (`ASSET_LOAN_RECEIVABLE` goes **UP** by +₹10,000)
- `CREDIT` `Alice Wallet` (`LIABILITY_CUSTOMER_WALLET` goes **UP** by +₹10,000)

Look at `/api/v1/ledger/audit-check`:
- `Total Assets (Vault + Loan Book) == Total Liabilities (Wallets + Escrow)` **STILL EQUALS 100%!**

> **Code to read:** [`LoanService.java`](../core-ledger-service/src/main/java/com/fincore/ledger/service/LoanService.java) and [`V4__kyc_loans_audit.sql`](../core-ledger-service/src/main/resources/db/migration/V4__kyc_loans_audit.sql).

---

## Lesson 2: KYC Gate & PII Masking

1. **KYC Gate:** `LoanService` refuses to apply/disburse a loan (`422 KYC_NOT_VERIFIED`) until a `COMPLIANCE_OFFICER` approves KYC (`PENDING → VERIFIED`).
2. **PII Masking:** [`PiiMasker.java`](../core-ledger-service/src/main/java/com/fincore/ledger/service/PiiMasker.java) masks PAN (`ABCDE1234F` → `ABCD****4F`) and emails **before** saving or writing audit logs so raw government IDs never leak into logs.

---

## Lesson 3: Stateless JWT + RBAC + Rate Limiting at the Gateway

Instead of duplicating security in every microservice, [`api-gateway`](../api-gateway/src/main/java/com/fincore/gateway/security/SecurityConfig.java) enforces:
1. **Authentication (`401`):** Verifies the HMAC-SHA256 JWT token via [`JwtService.java`](../api-gateway/src/main/java/com/fincore/gateway/security/JwtService.java).
2. **Role-Based Access Control (`403`):**
   - `CUSTOMER` can open wallets, transfer, and apply for loans—but **cannot** approve KYC or inspect `/api/v1/audit/logs` (`403 Forbidden`).
   - `COMPLIANCE_OFFICER` can approve KYC, view audit logs, and replay DLQ.
   - `ADMIN` can inspect system-wide `/api/v1/ledger/audit-check` and toggle chaos mode.
3. **Rate Limiting (`429`):** [`RedisRateLimiter.java`](../api-gateway/src/main/java/com/fincore/gateway/ratelimit/RedisRateLimiter.java) uses atomic Redis `INCR` + `EXPIRE` (with an automatic in-memory fallback when Redis is off).
4. **Distributed Tracing (`X-Trace-Id`):** Every request receives a correlation ID forwarded to downstream services and saved into `audit_logs`.

---

## 5 Sprint 3 Interview Answers (Backed by Your Code)

1. **"How do you model loans in a core banking ledger?"**
   > *"Loans are an `ASSET_LOAN_RECEIVABLE` account on the same double-entry ledger. Disbursement debits the Loan Book Asset and credits the Customer Wallet Liability, preserving `Assets == Liabilities`."*
2. **"Where do you enforce authentication, RBAC, and rate limiting?"**
   > *"At the edge `api-gateway` (`JwtAndRateLimitFilter` + `SecurityConfig`), which validates stateless HS256 JWTs, enforces per-user/IP rate limits via Redis `INCR` + TTL, and propagates `X-Actor-Id`, `X-Actor-Role`, and `X-Trace-Id` downstream."*
3. **"How do you prevent sensitive customer IDs from leaking in logs?"**
   > *"We mask PII at ingress (`PiiMasker`) before persisting to `customers` or `audit_logs`, so raw PAN numbers never appear in application logs or audit tables."*
4. **"How do you trace a bug across multiple microservices?"**
   > *"The gateway injects/preserves `X-Trace-Id` on every request and response, and downstream services record that `traceId` in immutable `audit_logs`."*
5. **"How do you enforce compliance gates before lending money?"**
   > *"`LoanService` checks `customer.getKycStatus() == KycStatus.VERIFIED` before loan creation and disbursement, rejecting unverified customers with `422 Unprocessable Entity`."*

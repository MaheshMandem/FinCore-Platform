# FinCore Ultra-Easy Learning Guide (Sprint 2)

In Sprint 1 you built the **Core Ledger** (safe internal money).  
In Sprint 2 you added **`payment-orchestrator`** — how banks send money **outside the bank** (UPI / ACH / SWIFT) when partner banks crash, time out, or return errors.

---

## Lesson 1: Why Sagas & Escrow Accounts Beat 2-Phase Commit (2PC)

You **cannot** hold an Oracle SQL database lock open while waiting 3 seconds for an external bank API (`2PC` fails at scale and blocks every other user).

Instead, real banks use an **Orchestrated Saga** + an **Escrow Suspense Account** (`ESCROW-INR-0001`):

| Step | What Happens | Double-Entry Movement | Alice | Escrow | Bank Vault | Balanced? |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| Start | Alice has ₹1,000 | — | **₹1,000** | ₹0 | ₹1,000 | Yes (`1000 == 1000`) |
| **1. Reserve** | Lock funds for payout | `DEBIT Alice`, `CREDIT Escrow` | **₹750** | **₹250** | ₹1,000 | Yes (`1000 == 1000`) |
| **2. Rail Call** | Call external bank API | *(No DB lock held!)* | ₹750 | ₹250 | ₹1,000 | Yes |
| **3a. Settle** | External bank says OK | `DEBIT Escrow`, `CREDIT Vault` | **₹750** | **₹0** | **₹750** | Yes (`750 == 750`) |
| **3b. Compensate** | External bank crashes (`503`) | `DEBIT Escrow`, `CREDIT Alice` | **₹1,000** | **₹0** | **₹1,000** | Yes (`1000 == 1000`) |

> **Code to read:** [`PaymentSagaService.java`](../payment-orchestrator/src/main/java/com/fincore/payment/service/PaymentSagaService.java) (65 lines) + [`TransferService.java`](../core-ledger-service/src/main/java/com/fincore/ledger/service/TransferService.java) (`reserveForPayment`, `settlePayment`, `compensatePayment`).

---

## Lesson 2: Transactional Outbox → Apache Kafka

Suppose `core-ledger-service` saved a transaction to Oracle SQL and then called `kafkaTemplate.send(...)`. If the network flickered for 100ms, the database would have the payment, **but Kafka wouldn't**!

**FinCore's Fix:**
1. `TransferService` writes `OutboxEvent` (`status = PENDING`) inside the **exact same SQL transaction** as `LedgerLine`.
2. [`OutboxPublisher.java`](../core-ledger-service/src/main/java/com/fincore/ledger/messaging/OutboxPublisher.java) polls `PENDING` rows, waits for Kafka's broker ACK, and only then marks them `PUBLISHED`.

---

## Lesson 3: Resilience4j Circuit Breaker (Protecting Your Thread Pool)

If a partner bank is down, retrying 10,000 user requests blindly exhausts all HTTP threads and crashes *your* entire platform (**cascading failure**).

In [`MockBankRailClient.java`](../payment-orchestrator/src/main/java/com/fincore/payment/client/MockBankRailClient.java):
- **Retry (`@Retry`):** Absorbs brief 50ms glitches (3 attempts with exponential backoff).
- **Circuit Breaker (`@CircuitBreaker`):** After 3 failed calls (`failureRateThreshold: 50%`), the breaker snaps **`OPEN`**. New calls fail fast in <1ms via `onRailFailure` and trigger automatic **Saga Compensation** back to Alice!

---

## Lesson 4: Dead-Letter Queues (DLQ) for Poison-Pill Messages

If a malformed event lands in Kafka topic `ledger.events`, an infinite retry loop would block every valid message behind it.
In [`LedgerEventConsumer.java`](../payment-orchestrator/src/main/java/com/fincore/payment/messaging/LedgerEventConsumer.java):
- `@RetryableTopic` retries twice, then moves the bad message to `ledger.events.DLT`.
- `@DltHandler` stores it in `dead_letter_events` so ops engineers can inspect and call `POST /api/v1/payments/dlq/replay`.

---

## 5 Sprint 2 Interview Answers (Backed by Your Code)

1. **"How do you handle distributed transactions across microservices without 2PC?"**
   > *"I use an Orchestrated Saga (`PaymentSagaService`) backed by an Escrow Suspense account in the double-entry ledger, so every intermediate state stays 100% balanced and failures execute a deterministic compensating refund."*
2. **"How do you guarantee DB-to-Kafka consistency?"**
   > *"The Transactional Outbox pattern (`outbox_events` table written in the same ACID transaction as `ledger_lines`, forwarded by `OutboxPublisher` only after Kafka broker acknowledgment)."*
3. **"What happens if a partner bank API hangs or returns 503s?"**
   > *"Resilience4j `@Retry` with exponential backoff handles transient blips, and `@CircuitBreaker` trips `OPEN` on sustained outages so the Saga fails fast and compensates the customer's wallet."*
4. **"How do you stop one bad Kafka message from blocking a consumer?"**
   > *"Spring Kafka `@RetryableTopic` routes poison-pill messages to a `.DLT` Dead-Letter Topic handled by `@DltHandler`, persisting them to `dead_letter_events` with a replay endpoint."*
5. **"How do you prevent Saga steps from double-executing on retries?"**
   > *"Every downstream call uses deterministic derived idempotency keys: `key + "-RESERVE"`, `key + "-SETTLE"`, and `key + "-COMPENSATE"`."*

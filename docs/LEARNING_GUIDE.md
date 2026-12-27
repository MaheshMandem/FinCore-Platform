# FinCore Ultra-Easy Learning Guide (Sprint 1)

Welcome! This guide explains **how real banks move money** using the exact files in this repository—no jargon, no fluff.

---

## Lesson 1: Why Banks Never Just Run `UPDATE balance = balance - 100`

Imagine you run:
```sql
UPDATE accounts SET balance = balance - 500 WHERE id = 'Alice';
UPDATE accounts SET balance = balance + 500 WHERE id = 'Bob';
```
**Why interviewers reject this immediately:**
1. **No Audit Trail:** Tomorrow, Alice asks *"Where did my ₹500 go?"* You only have the current number, not the history.
2. **Silent Corruption:** If the server crashes between line 1 and line 2, ₹500 vanishes from the universe.

### How FinCore Solves It (Double-Entry Accounting)
Look at `V1__init_ledger_schema.sql` and `TransferService.java`:
Every single transaction creates **1 `journal_entries` header** + **2 immutable `ledger_lines`** (`DEBIT` and `CREDIT`).

| Step | What Happened | DEBIT (Left Hand) | CREDIT (Right Hand) | Vault (Bank Asset) | Alice (Liability) | Bob (Liability) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | Alice deposits ₹1,000 | `SYSTEM_VAULT` +₹1,000 | `Alice` +₹1,000 | **₹1,000** | **₹1,000** | ₹0 |
| 2 | Alice sends Bob ₹300 | `Alice` -₹300 | `Bob` +₹300 | ₹1,000 | **₹700** | **₹300** |
| 3 | Alice withdraws ₹200 | `Alice` -₹200 | `SYSTEM_VAULT` -₹200 | **₹800** | **₹500** | ₹300 |

Look at the two **unbreakable bank invariants** checked live by `GET /api/v1/ledger/audit-check`:
1. `SUM(ALL DEBITS) == SUM(ALL CREDITS)` (`₹1,500 == ₹1,500`)
2. `Bank Vault Cash (Assets) == Sum of All Customer Wallets (Liabilities)` (`₹800 == ₹500 + ₹300`)

> **Code to read:** [`AccountType.java`](../core-ledger-service/src/main/java/com/fincore/ledger/domain/AccountType.java) (25 lines!) shows the exact Asset vs. Liability sign rule.

---

## Lesson 2: How Deadlocks Happen & How 2 Lines of Code Prevent Them

Suppose at the **exact same millisecond**:
- **Thread 1** transfers `Alice → Bob`: locks `Alice`, then waits to lock `Bob`.
- **Thread 2** transfers `Bob → Alice`: locks `Bob`, then waits to lock `Alice`.

Both threads wait forever = **Database Deadlock!**

### FinCore's Deadlock-Free Fix
In `TransferService.java`:
```java
String firstLockId = debitAccountId.compareTo(creditAccountId) < 0 ? debitAccountId : creditAccountId;
String secondLockId = firstLockId.equals(debitAccountId) ? creditAccountId : debitAccountId;

Account firstLocked = lockAccount(firstLockId);   // SELECT ... FOR UPDATE
Account secondLocked = lockAccount(secondLockId); // SELECT ... FOR UPDATE
```
Because **every thread** always locks the smaller ID first (`Alice` before `Bob`), a circular wait is **mathematically impossible**.

> **Proof in this repo:** Run `TransferServiceIntegrationTest.concurrentBidirectionalTransfersNeverDeadlockOrLoseMoney()` — it launches **50 simultaneous threads** transferring both ways!

---

## Lesson 3: Idempotency (Why Network Retries Don't Double-Charge)

Suppose a user taps **Pay ₹500** in an elevator. The server succeeds, commits to Oracle SQL, and sends back `200 OK`—but the phone loses signal before receiving it. The app retries automatically!

**FinCore's Two-Layer Protection:**
1. Every money API requires an `Idempotency-Key` header (e.g., `pay-req-9981`).
2. `journal_entries.idempotency_key` has a `UNIQUE` constraint in SQL.
3. On retry, `TransferService` finds the existing `JournalEntry` and returns the exact original receipt with `"idempotentReplay": true`—without moving a single rupee again!

---

## Lesson 4: What Is `outbox_events` Doing Here?

Notice `TransferService` saves an `OutboxEvent` inside the **same database transaction** as the `LedgerLine` rows.
- **Why?** If we updated the DB and then called Kafka directly, a crash right after DB commit would leave Kafka unaware of the payment (the **Dual-Write Problem**).
- By saving to `outbox_events` atomically in the DB, **Sprint 2** will simply poll `PENDING` events and publish them to Apache Kafka with guaranteed at-least-once delivery!

---

## 5 Ready-to-Use Interview Answers (Backed by Your Code)

1. **"How do you store money in Java & SQL?"**
   > *"Never `double` or `float` due to binary rounding errors. I use `BigDecimal` in Java mapped to `NUMBER(19,4)` in Oracle SQL (`Account.java`, `V1__init_ledger_schema.sql`)."*
2. **"How do you prevent race conditions on concurrent wallet transfers?"**
   > *"Pessimistic row locking (`SELECT ... FOR UPDATE` in `AccountRepository.findByIdForUpdate`) combined with deterministic `minId -> maxId` lock ordering so bidirectional transfers never deadlock, verified by a 50-thread JUnit stress test."*
3. **"How do you handle duplicate payment retries?"**
   > *"An `Idempotency-Key` header backed by a `UNIQUE` database constraint on `journal_entries.idempotency_key` and `DataIntegrityViolationException` race handling in `TransferService`."*
4. **"How do you audit that your ledger hasn't lost money?"**
   > *"Every transaction writes balanced DEBIT and CREDIT rows into an append-only `ledger_lines` table, and `/api/v1/ledger/audit-check` verifies both `SUM(debits) == SUM(credits)` and `Assets == Liabilities`."*
5. **"How do you avoid DB-to-Kafka inconsistency?"**
   > *"Transactional Outbox (`outbox_events` table) committed in the same ACID transaction as the ledger entries."*

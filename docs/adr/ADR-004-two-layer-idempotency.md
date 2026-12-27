# ADR-004: Two-Layer Idempotency (API Key + DB Unique Constraint)

- **Status:** Accepted
- **Files:** `V1__init_ledger_schema.sql`, `TransferService.java`, `PaymentSagaService.java`

## Context
Mobile networks and API gateways retry timed-out payment requests. Without idempotency, retries double-charge customers.

## Decision
Every mutating money endpoint requires an `Idempotency-Key` header enforced by:
1. Fast-path lookup on `journal_entries.idempotency_key` / `payment_sagas.idempotency_key`.
2. Database `UNIQUE` constraint safety net catching simultaneous nanosecond races via `DataIntegrityViolationException`, returning the original receipt with `idempotentReplay: true`.
3. Derived Saga step keys (`key-RESERVE`, `key-SETTLE`, `key-COMPENSATE`).

## Consequences
- Safe client retries across network partitions and multi-step Sagas with zero duplicate charges.

# ADR-003: Transactional Outbox + Escrow Saga Over Two-Phase Commit (2PC)

- **Status:** Accepted
- **Files:** `OutboxEvent.java`, `OutboxPublisher.java`, `PaymentSagaService.java`, `MockBankRailClient.java`

## Context
External partner rails (UPI/ACH/SWIFT) take seconds or fail unpredictably. Holding an Oracle DB lock across an HTTP call (2PC) stalls throughput, while direct DB + Kafka writes risk dual-write split-brain.

## Decision
1. Persist `outbox_events` (`PENDING`) inside the **same SQL transaction** as `ledger_lines`; `OutboxPublisher` forwards to Kafka and marks `PUBLISHED` only after broker ACK.
2. `PaymentSagaService` orchestrates an **Escrow Saga**: `Customer → ESCROW` (reserve), call Resilience4j-guarded bank rail, then `ESCROW → VAULT` (settle) or `ESCROW → Customer` (compensate).

## Consequences
- `Assets == Liabilities` holds at every intermediate millisecond of an external payment.
- Partner outages trip Resilience4j Circuit Breaker `OPEN` and automatically refund reserved funds.

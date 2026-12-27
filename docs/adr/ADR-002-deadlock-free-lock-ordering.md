# ADR-002: Deterministic Lock Ordering + Pessimistic Row Locking Over Distributed Locks

- **Status:** Accepted
- **Files:** `AccountRepository.java`, `TransferService.java`, `TransferServiceIntegrationTest.java`

## Context
Concurrent bidirectional transfers (`A → B` and `B → A` at the same millisecond) cause classic database deadlocks when Thread 1 locks `A` then `B` while Thread 2 locks `B` then `A`. Distributed locks (e.g., Redlock) add network hops and clock-skew failure modes.

## Decision
Use database-native row-level locking (`SELECT ... FOR UPDATE` via `LockModeType.PESSIMISTIC_WRITE`) combined with **deterministic lexicographical ID sorting** (`min(id1, id2)` locked before `max(id1, id2)`), plus `@Version` optimistic locking on `Account`.

## Consequences
- Circular wait is mathematically impossible—proven by our 50-thread bidirectional stress test (`TransferServiceIntegrationTest`).
- Zero extra distributed lock infrastructure required for single-ledger ACID consistency.

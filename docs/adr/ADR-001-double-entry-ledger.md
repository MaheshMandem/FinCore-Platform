# ADR-001: Append-Only Double-Entry Ledger Over Mutable Balance Columns

- **Status:** Accepted
- **Files:** `V1__init_ledger_schema.sql`, `AccountType.java`, `TransferService.java`

## Context
A naive payment app updates `accounts.balance` directly (`balance = balance - X`). Under crashes, audits, or disputes, a single mutable column cannot prove where money came from or went.

## Decision
Every monetary event writes **1 `journal_entries` row** and **2 balanced `ledger_lines` rows** (`DEBIT` and `CREDIT`) into an append-only table, while `accounts.balance` acts only as a cached materialization updated atomically inside the same ACID transaction.

## Consequences
- `SUM(ALL DEBITS) == SUM(ALL CREDITS)` and `Assets == Liabilities` are verifiable live via `/api/v1/ledger/audit-check`.
- Wallets, Clearing Vaults, Escrow Suspense, and Loan Receivable Books all share one unified general ledger.

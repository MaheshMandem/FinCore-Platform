-- FinCore Sprint 1: Immutable Double-Entry Ledger + Transactional Outbox Schema
-- Compatible with both Oracle 23ai Free and H2 (MODE=Oracle)

CREATE TABLE accounts (
    id              VARCHAR2(36) PRIMARY KEY,
    account_number  VARCHAR2(24) NOT NULL UNIQUE,
    owner_name      VARCHAR2(120) NOT NULL,
    account_type    VARCHAR2(30) NOT NULL,
    currency        VARCHAR2(3)  NOT NULL,
    balance         NUMBER(19,4) NOT NULL,
    version         NUMBER(19)   DEFAULT 0 NOT NULL,
    created_at      TIMESTAMP    DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE journal_entries (
    id               VARCHAR2(36) PRIMARY KEY,
    idempotency_key  VARCHAR2(100) NOT NULL UNIQUE,
    reference_type   VARCHAR2(30)  NOT NULL,
    description      VARCHAR2(255),
    status           VARCHAR2(20)  NOT NULL,
    created_at       TIMESTAMP     DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE ledger_lines (
    id                VARCHAR2(36) PRIMARY KEY,
    journal_entry_id  VARCHAR2(36) NOT NULL REFERENCES journal_entries(id),
    account_id        VARCHAR2(36) NOT NULL REFERENCES accounts(id),
    entry_type        VARCHAR2(10) NOT NULL,
    amount            NUMBER(19,4) NOT NULL CHECK (amount > 0),
    balance_after     NUMBER(19,4) NOT NULL,
    created_at        TIMESTAMP    DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE outbox_events (
    id              VARCHAR2(36) PRIMARY KEY,
    aggregate_type  VARCHAR2(50) NOT NULL,
    aggregate_id    VARCHAR2(36) NOT NULL,
    event_type      VARCHAR2(50) NOT NULL,
    payload         CLOB         NOT NULL,
    status          VARCHAR2(20) DEFAULT 'PENDING' NOT NULL,
    created_at      TIMESTAMP    DEFAULT CURRENT_TIMESTAMP NOT NULL
);

-- Indexes for fast bank statement queries & outbox polling
CREATE INDEX idx_ledger_lines_account ON ledger_lines(account_id, created_at);
CREATE INDEX idx_ledger_lines_journal ON ledger_lines(journal_entry_id);
CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at);

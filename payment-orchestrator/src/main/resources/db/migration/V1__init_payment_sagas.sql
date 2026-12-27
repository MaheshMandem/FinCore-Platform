CREATE TABLE payment_sagas (
    id                    VARCHAR2(36) PRIMARY KEY,
    idempotency_key       VARCHAR2(100) NOT NULL UNIQUE,
    source_account_id     VARCHAR2(36)  NOT NULL,
    beneficiary_iban      VARCHAR2(40)  NOT NULL,
    currency              VARCHAR2(3)   NOT NULL,
    amount                NUMBER(19,4)  NOT NULL CHECK (amount > 0),
    state                 VARCHAR2(30)  NOT NULL,
    failure_reason        VARCHAR2(255),
    reserve_journal_id    VARCHAR2(36),
    settlement_journal_id VARCHAR2(36),
    created_at            TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at            TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE dead_letter_events (
    id            VARCHAR2(36) PRIMARY KEY,
    topic         VARCHAR2(100) NOT NULL,
    payload       CLOB          NOT NULL,
    error_reason  VARCHAR2(255),
    replayed      NUMBER(1)     DEFAULT 0 NOT NULL,
    created_at    TIMESTAMP     DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_payment_sagas_account ON payment_sagas(source_account_id, created_at);
CREATE INDEX idx_dlq_replayed ON dead_letter_events(replayed, created_at);

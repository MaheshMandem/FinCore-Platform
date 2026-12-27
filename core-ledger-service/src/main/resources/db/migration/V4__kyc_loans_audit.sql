-- Sprint 3: Customer Onboarding/KYC, Loans on the Double-Entry Ledger, and Immutable Audit Trail

CREATE TABLE customers (
    id          VARCHAR2(36) PRIMARY KEY,
    full_name   VARCHAR2(120) NOT NULL,
    email       VARCHAR2(150) NOT NULL UNIQUE,
    pan_masked  VARCHAR2(20)  NOT NULL,
    kyc_status  VARCHAR2(20)  NOT NULL,
    kyc_remarks VARCHAR2(255),
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE loans (
    id                      VARCHAR2(36) PRIMARY KEY,
    customer_id             VARCHAR2(36) NOT NULL REFERENCES customers(id),
    wallet_account_id       VARCHAR2(36) NOT NULL REFERENCES accounts(id),
    currency                VARCHAR2(3)  NOT NULL,
    principal_amount        NUMBER(19,4) NOT NULL CHECK (principal_amount > 0),
    status                  VARCHAR2(20) NOT NULL,
    disbursement_journal_id VARCHAR2(36),
    repayment_journal_id    VARCHAR2(36),
    created_at              TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at              TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE audit_logs (
    id            VARCHAR2(36) PRIMARY KEY,
    actor_id      VARCHAR2(100) NOT NULL,
    actor_role    VARCHAR2(40)  NOT NULL,
    action        VARCHAR2(60)  NOT NULL,
    resource_type VARCHAR2(40)  NOT NULL,
    resource_id   VARCHAR2(36)  NOT NULL,
    details       VARCHAR2(500),
    trace_id      VARCHAR2(64),
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_loans_customer ON loans(customer_id, created_at);
CREATE INDEX idx_audit_created ON audit_logs(created_at);

-- Seed Loan Receivable Asset Accounts so loan disbursements balance Assets == Liabilities
INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('LOAN-BOOK-INR-0001', 'LOAN-BOOK-INR', 'FinCore Loan Receivable Book (INR)', 'ASSET_LOAN_RECEIVABLE', 'INR', 0.0000, 0);

INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('LOAN-BOOK-USD-0001', 'LOAN-BOOK-USD', 'FinCore Loan Receivable Book (USD)', 'ASSET_LOAN_RECEIVABLE', 'USD', 0.0000, 0);

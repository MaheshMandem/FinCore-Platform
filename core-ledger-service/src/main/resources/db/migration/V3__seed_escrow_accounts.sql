-- Seed Escrow / Suspense Accounts (Liabilities) for In-Flight External Payment Sagas.
-- Reserving funds moves Customer Wallet -> Escrow so money cannot be double-spent while external rails run,
-- while keeping Total Assets == Total Liabilities balanced at every millisecond.

INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('ESCROW-INR-0001', 'ESCROW-INR', 'FinCore Pending Settlement Escrow (INR)', 'LIABILITY_ESCROW_SUSPENSE', 'INR', 0.0000, 0);

INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('ESCROW-USD-0001', 'ESCROW-USD', 'FinCore Pending Settlement Escrow (USD)', 'LIABILITY_ESCROW_SUSPENSE', 'USD', 0.0000, 0);

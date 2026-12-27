-- Seed Bank Clearing Vault Accounts (Assets) for Double-Entry Accounting
-- Every customer deposit debits this vault (bank cash increases) and credits customer wallet (liability increases).

INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('VAULT-INR-0001', 'VAULT-INR', 'FinCore Clearing Vault (INR)', 'ASSET_CLEARING_VAULT', 'INR', 0.0000, 0);

INSERT INTO accounts (id, account_number, owner_name, account_type, currency, balance, version)
VALUES ('VAULT-USD-0001', 'VAULT-USD', 'FinCore Clearing Vault (USD)', 'ASSET_CLEARING_VAULT', 'USD', 0.0000, 0);

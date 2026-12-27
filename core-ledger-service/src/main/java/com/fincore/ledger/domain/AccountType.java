package com.fincore.ledger.domain;

import java.math.BigDecimal;

/**
 * Normal-balance rules from real bank accounting:
 * - ASSET accounts (Bank Cash Vault, Loan Receivable Book) increase on DEBIT, decrease on CREDIT.
 * - LIABILITY accounts (Customer Wallets, Pending Escrow Suspense) increase on CREDIT, decrease on DEBIT.
 */
public enum AccountType {
    ASSET_CLEARING_VAULT(true),
    ASSET_LOAN_RECEIVABLE(true),
    LIABILITY_CUSTOMER_WALLET(false),
    LIABILITY_ESCROW_SUSPENSE(false);

    private final boolean debitIncreasesBalance;

    AccountType(boolean debitIncreasesBalance) {
        this.debitIncreasesBalance = debitIncreasesBalance;
    }

    public boolean isAsset() {
        return debitIncreasesBalance;
    }

    public BigDecimal signedDelta(EntryType entryType, BigDecimal amount) {
        boolean isDebit = entryType == EntryType.DEBIT;
        boolean increases = (debitIncreasesBalance && isDebit) || (!debitIncreasesBalance && !isDebit);
        return increases ? amount : amount.negate();
    }
}

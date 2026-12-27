package com.fincore.ledger.domain;

public enum ReferenceType {
    DEPOSIT,
    WITHDRAWAL,
    INTERNAL_TRANSFER,
    PAYMENT_RESERVE,
    PAYMENT_SETTLE,
    PAYMENT_COMPENSATE,
    LOAN_DISBURSEMENT,
    LOAN_REPAYMENT
}

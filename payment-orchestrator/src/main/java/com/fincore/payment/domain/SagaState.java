package com.fincore.payment.domain;

public enum SagaState {
    INITIATED,
    PENDING_REVIEW,
    FUNDS_RESERVED,
    SETTLED,
    COMPENSATED,
    BLOCKED_FRAUD
}

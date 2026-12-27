package com.fincore.payment.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Tracks the multi-step Saga state for an external interbank payout.
 * WHY IN A BANK: Each Saga step uses deterministic idempotency keys against the Core Ledger,
 * ensuring crash recovery or retries never reserve or refund twice.
 */
@Entity
@Table(name = "payment_sagas")
public class PaymentSaga {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "source_account_id", nullable = false, length = 36)
    private String sourceAccountId;

    @Column(name = "beneficiary_iban", nullable = false, length = 40)
    private String beneficiaryIban;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SagaState state;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "reserve_journal_id", length = 36)
    private String reserveJournalId;

    @Column(name = "settlement_journal_id", length = 36)
    private String settlementJournalId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentSaga() {
    }

    public static PaymentSaga initiated(String idempotencyKey, String sourceAccountId,
                                        String beneficiaryIban, String currency, BigDecimal amount) {
        PaymentSaga saga = new PaymentSaga();
        saga.id = UUID.randomUUID().toString();
        saga.idempotencyKey = idempotencyKey;
        saga.sourceAccountId = sourceAccountId;
        saga.beneficiaryIban = beneficiaryIban;
        saga.currency = currency.toUpperCase();
        saga.amount = amount;
        saga.state = SagaState.INITIATED;
        saga.createdAt = Instant.now();
        saga.updatedAt = saga.createdAt;
        return saga;
    }

    public void markReserved(String reserveJournalId) {
        this.state = SagaState.FUNDS_RESERVED;
        this.reserveJournalId = reserveJournalId;
        this.updatedAt = Instant.now();
    }

    public void markPendingReview(String reserveJournalId, String reason) {
        this.state = SagaState.PENDING_REVIEW;
        this.reserveJournalId = reserveJournalId;
        this.failureReason = reason != null && reason.length() > 250 ? reason.substring(0, 250) : reason;
        this.updatedAt = Instant.now();
    }

    public void markBlockedFraud(String reason) {
        this.state = SagaState.BLOCKED_FRAUD;
        this.failureReason = reason != null && reason.length() > 250 ? reason.substring(0, 250) : reason;
        this.updatedAt = Instant.now();
    }

    public void markSettled(String settlementJournalId) {
        this.state = SagaState.SETTLED;
        this.settlementJournalId = settlementJournalId;
        this.failureReason = null;
        this.updatedAt = Instant.now();
    }

    public void markCompensated(String settlementJournalId, String failureReason) {
        this.state = SagaState.COMPENSATED;
        this.settlementJournalId = settlementJournalId;
        this.failureReason = failureReason != null && failureReason.length() > 250
                ? failureReason.substring(0, 250) : failureReason;
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getSourceAccountId() { return sourceAccountId; }
    public String getBeneficiaryIban() { return beneficiaryIban; }
    public String getCurrency() { return currency; }
    public BigDecimal getAmount() { return amount; }
    public SagaState getState() { return state; }
    public String getFailureReason() { return failureReason; }
    public String getReserveJournalId() { return reserveJournalId; }
    public String getSettlementJournalId() { return settlementJournalId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

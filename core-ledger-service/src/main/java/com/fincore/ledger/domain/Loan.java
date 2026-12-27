package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "loans")
public class Loan {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "customer_id", nullable = false, length = 36)
    private String customerId;

    @Column(name = "wallet_account_id", nullable = false, length = 36)
    private String walletAccountId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "principal_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal principalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanStatus status;

    @Column(name = "disbursement_journal_id", length = 36)
    private String disbursementJournalId;

    @Column(name = "repayment_journal_id", length = 36)
    private String repaymentJournalId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Loan() {
    }

    public static Loan apply(String customerId, String walletAccountId, String currency, BigDecimal principalAmount) {
        Loan loan = new Loan();
        loan.id = UUID.randomUUID().toString();
        loan.customerId = customerId;
        loan.walletAccountId = walletAccountId;
        loan.currency = currency.toUpperCase();
        loan.principalAmount = principalAmount;
        loan.status = LoanStatus.APPLIED;
        loan.createdAt = Instant.now();
        loan.updatedAt = loan.createdAt;
        return loan;
    }

    public void markDisbursed(String journalId) {
        this.status = LoanStatus.DISBURSED;
        this.disbursementJournalId = journalId;
        this.updatedAt = Instant.now();
    }

    public void markRepaid(String journalId) {
        this.status = LoanStatus.REPAID;
        this.repaymentJournalId = journalId;
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getCustomerId() { return customerId; }
    public String getWalletAccountId() { return walletAccountId; }
    public String getCurrency() { return currency; }
    public BigDecimal getPrincipalAmount() { return principalAmount; }
    public LoanStatus getStatus() { return status; }
    public String getDisbursementJournalId() { return disbursementJournalId; }
    public String getRepaymentJournalId() { return repaymentJournalId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

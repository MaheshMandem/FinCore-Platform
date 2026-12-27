package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Append-only immutable leg of a JournalEntry.
 * WHY IN A BANK: Ledger lines are NEVER updated or deleted. Mistakes are fixed by posting
 * a reversing entry, giving regulators a 100% tamper-evident financial history.
 */
@Entity
@Table(name = "ledger_lines")
public class LedgerLine {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "journal_entry_id", nullable = false, length = 36)
    private String journalEntryId;

    @Column(name = "account_id", nullable = false, length = 36)
    private String accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 10)
    private EntryType entryType;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 4)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerLine() {
    }

    public static LedgerLine of(String journalEntryId, String accountId, EntryType entryType,
                                BigDecimal amount, BigDecimal balanceAfter) {
        LedgerLine line = new LedgerLine();
        line.id = UUID.randomUUID().toString();
        line.journalEntryId = journalEntryId;
        line.accountId = accountId;
        line.entryType = entryType;
        line.amount = amount;
        line.balanceAfter = balanceAfter;
        line.createdAt = Instant.now();
        return line;
    }

    public String getId() { return id; }
    public String getJournalEntryId() { return journalEntryId; }
    public String getAccountId() { return accountId; }
    public EntryType getEntryType() { return entryType; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public Instant getCreatedAt() { return createdAt; }
}

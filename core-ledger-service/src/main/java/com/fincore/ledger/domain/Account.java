package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents a wallet or internal bank clearing account.
 * WHY IN A BANK: Balances are always BigDecimal (exact decimal arithmetic, never floating-point)
 * and guarded by both optimistic (@Version) and pessimistic (SELECT FOR UPDATE) locking.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "account_number", nullable = false, unique = true, length = 24)
    private String accountNumber;

    @Column(name = "owner_name", nullable = false, length = 120)
    private String ownerName;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 30)
    private AccountType accountType;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
    }

    public static Account openWallet(String accountNumber, String ownerName, String currency) {
        Account account = new Account();
        account.id = UUID.randomUUID().toString();
        account.accountNumber = accountNumber;
        account.ownerName = ownerName;
        account.accountType = AccountType.LIABILITY_CUSTOMER_WALLET;
        account.currency = currency.toUpperCase();
        account.balance = BigDecimal.ZERO.setScale(4);
        account.version = 0L;
        account.createdAt = Instant.now();
        return account;
    }

    /**
     * Applies a DEBIT or CREDIT posting using this account's normal-balance rule.
     */
    public BigDecimal applyLedgerEntry(EntryType entryType, BigDecimal amount) {
        BigDecimal nextBalance = this.balance.add(this.accountType.signedDelta(entryType, amount));
        this.balance = nextBalance;
        return nextBalance;
    }

    public String getId() { return id; }
    public String getAccountNumber() { return accountNumber; }
    public String getOwnerName() { return ownerName; }
    public AccountType getAccountType() { return accountType; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
}

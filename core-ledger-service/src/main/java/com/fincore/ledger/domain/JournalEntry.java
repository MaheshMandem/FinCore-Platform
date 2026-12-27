package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Header record for one atomic business transaction (Deposit, Withdrawal, or Transfer).
 * WHY IN A BANK: idempotency_key has a UNIQUE constraint in Oracle SQL so network retries
 * can never create duplicate money movements.
 */
@Entity
@Table(name = "journal_entries")
public class JournalEntry {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", nullable = false, length = 30)
    private ReferenceType referenceType;

    @Column(length = 255)
    private String description;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected JournalEntry() {
    }

    public static JournalEntry posted(String idempotencyKey, ReferenceType referenceType, String description) {
        JournalEntry entry = new JournalEntry();
        entry.id = UUID.randomUUID().toString();
        entry.idempotencyKey = idempotencyKey;
        entry.referenceType = referenceType;
        entry.description = description;
        entry.status = "POSTED";
        entry.createdAt = Instant.now();
        return entry;
    }

    public String getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public ReferenceType getReferenceType() { return referenceType; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}

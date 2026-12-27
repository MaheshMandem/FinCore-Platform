package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(name = "pan_masked", nullable = false, length = 20)
    private String panMasked;

    @Enumerated(EnumType.STRING)
    @Column(name = "kyc_status", nullable = false, length = 20)
    private KycStatus kycStatus;

    @Column(name = "kyc_remarks", length = 255)
    private String kycRemarks;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Customer() {
    }

    public static Customer register(String fullName, String email, String panMasked) {
        Customer customer = new Customer();
        customer.id = UUID.randomUUID().toString();
        customer.fullName = fullName;
        customer.email = email;
        customer.panMasked = panMasked;
        customer.kycStatus = KycStatus.PENDING;
        customer.kycRemarks = "Awaiting KYC verification";
        customer.createdAt = Instant.now();
        customer.updatedAt = customer.createdAt;
        return customer;
    }

    public void applyKycDecision(KycStatus decision, String remarks) {
        this.kycStatus = decision;
        this.kycRemarks = remarks;
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getPanMasked() { return panMasked; }
    public KycStatus getKycStatus() { return kycStatus; }
    public String getKycRemarks() { return kycRemarks; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

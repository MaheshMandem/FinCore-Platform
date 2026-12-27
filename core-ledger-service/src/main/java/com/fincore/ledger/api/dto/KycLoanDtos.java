package com.fincore.ledger.api.dto;

import com.fincore.ledger.domain.AuditLog;
import com.fincore.ledger.domain.Customer;
import com.fincore.ledger.domain.KycStatus;
import com.fincore.ledger.domain.Loan;
import com.fincore.ledger.domain.LoanStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.time.Instant;

public final class KycLoanDtos {

    private KycLoanDtos() {
    }

    public record RegisterCustomerRequest(
            @NotBlank(message = "fullName is required")
            String fullName,
            @NotBlank(message = "email is required")
            @Email(message = "valid email required")
            String email,
            @NotBlank(message = "panNumber is required")
            String panNumber
    ) {}

    public record KycDecisionRequest(
            @NotNull(message = "decision is required (VERIFIED or REJECTED)")
            KycStatus decision,
            String remarks
    ) {}

    public record CustomerResponse(
            String id,
            String fullName,
            String email,
            String panMasked,
            KycStatus kycStatus,
            String kycRemarks,
            Instant updatedAt
    ) {
        public static CustomerResponse from(Customer c) {
            return new CustomerResponse(c.getId(), c.getFullName(), c.getEmail(),
                    c.getPanMasked(), c.getKycStatus(), c.getKycRemarks(), c.getUpdatedAt());
        }
    }

    public record ApplyLoanRequest(
            @NotBlank(message = "customerId is required")
            String customerId,
            @NotBlank(message = "walletAccountId is required")
            String walletAccountId,
            @NotBlank(message = "currency is required")
            @Pattern(regexp = "INR|USD", message = "Supported currencies: INR, USD")
            String currency,
            @NotNull(message = "principalAmount is required")
            @DecimalMin(value = "1.00", message = "principalAmount must be >= 1.00")
            BigDecimal principalAmount
    ) {}

    public record LoanResponse(
            String id,
            String customerId,
            String walletAccountId,
            String currency,
            BigDecimal principalAmount,
            LoanStatus status,
            String disbursementJournalId,
            String repaymentJournalId,
            Instant updatedAt
    ) {
        public static LoanResponse from(Loan l) {
            return new LoanResponse(l.getId(), l.getCustomerId(), l.getWalletAccountId(),
                    l.getCurrency(), l.getPrincipalAmount(), l.getStatus(),
                    l.getDisbursementJournalId(), l.getRepaymentJournalId(), l.getUpdatedAt());
        }
    }

    public record AuditLogResponse(
            String id,
            String actorId,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String details,
            String traceId,
            Instant createdAt
    ) {
        public static AuditLogResponse from(AuditLog log) {
            return new AuditLogResponse(log.getId(), log.getActorId(), log.getActorRole(),
                    log.getAction(), log.getResourceType(), log.getResourceId(),
                    log.getDetails(), log.getTraceId(), log.getCreatedAt());
        }
    }
}

package com.fincore.ledger.api.dto;

import com.fincore.ledger.domain.Account;
import com.fincore.ledger.domain.AccountType;
import com.fincore.ledger.domain.EntryType;
import com.fincore.ledger.domain.LedgerLine;
import com.fincore.ledger.domain.ReferenceType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class LedgerDtos {

    private LedgerDtos() {
    }

    public record CreateAccountRequest(
            @NotBlank(message = "ownerName is required")
            String ownerName,
            @NotBlank(message = "currency is required")
            @Pattern(regexp = "INR|USD", message = "Supported currencies: INR, USD")
            String currency
    ) {}

    public record AccountResponse(
            String id,
            String accountNumber,
            String ownerName,
            AccountType accountType,
            String currency,
            BigDecimal balance,
            Instant createdAt
    ) {
        public static AccountResponse from(Account account) {
            return new AccountResponse(
                    account.getId(),
                    account.getAccountNumber(),
                    account.getOwnerName(),
                    account.getAccountType(),
                    account.getCurrency(),
                    account.getBalance(),
                    account.getCreatedAt()
            );
        }
    }

    public record CashActionRequest(
            @NotBlank(message = "accountId is required")
            String accountId,
            @NotNull(message = "amount is required")
            @DecimalMin(value = "0.01", message = "amount must be >= 0.01")
            BigDecimal amount,
            String description
    ) {}

    public record TransferRequest(
            @NotBlank(message = "fromAccountId is required")
            String fromAccountId,
            @NotBlank(message = "toAccountId is required")
            String toAccountId,
            @NotNull(message = "amount is required")
            @DecimalMin(value = "0.01", message = "amount must be >= 0.01")
            BigDecimal amount,
            String description
    ) {}

    public record LedgerLineResponse(
            String id,
            String accountId,
            EntryType entryType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            Instant createdAt
    ) {
        public static LedgerLineResponse from(LedgerLine line) {
            return new LedgerLineResponse(
                    line.getId(),
                    line.getAccountId(),
                    line.getEntryType(),
                    line.getAmount(),
                    line.getBalanceAfter(),
                    line.getCreatedAt()
            );
        }
    }

    public record TransactionReceipt(
            String journalEntryId,
            String idempotencyKey,
            ReferenceType referenceType,
            String status,
            boolean idempotentReplay,
            List<LedgerLineResponse> lines,
            Instant createdAt
    ) {}

    public record AuditCheckResponse(
            BigDecimal totalDebits,
            BigDecimal totalCredits,
            boolean doubleEntryBalanced,
            BigDecimal totalVaultAssets,
            BigDecimal totalCustomerLiabilities,
            boolean accountingEquationBalanced
    ) {}
}

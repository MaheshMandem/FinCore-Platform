package com.fincore.ledger.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.ledger.api.dto.LedgerDtos.AuditCheckResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CashActionRequest;
import com.fincore.ledger.api.dto.LedgerDtos.LedgerLineResponse;
import com.fincore.ledger.api.dto.LedgerDtos.TransactionReceipt;
import com.fincore.ledger.api.dto.LedgerDtos.TransferRequest;
import com.fincore.ledger.domain.Account;
import com.fincore.ledger.domain.AccountType;
import com.fincore.ledger.domain.EntryType;
import com.fincore.ledger.domain.JournalEntry;
import com.fincore.ledger.domain.LedgerLine;
import com.fincore.ledger.domain.OutboxEvent;
import com.fincore.ledger.domain.ReferenceType;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.repository.AccountRepository;
import com.fincore.ledger.repository.JournalEntryRepository;
import com.fincore.ledger.repository.LedgerLineRepository;
import com.fincore.ledger.repository.OutboxEventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * Core Double-Entry Money Movement Engine.
 *
 * WHY IN A BANK:
 * 1. Every transaction posts a balanced DEBIT + CREDIT pair (never a standalone balance edit).
 * 2. Both accounts are locked in deterministic ID order (minId -> maxId) to prevent deadlocks.
 * 3. Idempotency keys guarantee safe client retries without double-charging.
 */
@Service
public class TransferService {

    private static final Map<String, String> VAULT_IDS_BY_CURRENCY = Map.of(
            "INR", "VAULT-INR-0001",
            "USD", "VAULT-USD-0001"
    );
    private static final Map<String, String> ESCROW_IDS_BY_CURRENCY = Map.of(
            "INR", "ESCROW-INR-0001",
            "USD", "ESCROW-USD-0001"
    );
    private static final Map<String, String> LOAN_BOOK_IDS_BY_CURRENCY = Map.of(
            "INR", "LOAN-BOOK-INR-0001",
            "USD", "LOAN-BOOK-USD-0001"
    );

    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final LedgerLineRepository ledgerLineRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public TransferService(AccountRepository accountRepository,
                           JournalEntryRepository journalEntryRepository,
                           LedgerLineRepository ledgerLineRepository,
                           OutboxEventRepository outboxEventRepository,
                           TransactionTemplate transactionTemplate,
                           ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.ledgerLineRepository = ledgerLineRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    public TransactionReceipt deposit(String idempotencyKey, CashActionRequest request) {
        Account customer = findAccountReadOnly(request.accountId());
        String vaultId = resolveVaultId(customer.getCurrency());
        // Bank Asset Vault increases (DEBIT), Customer Wallet Liability increases (CREDIT)
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.DEPOSIT,
                vaultId,
                customer.getId(),
                request.amount(),
                request.description() != null ? request.description() : "Cash deposit",
                false
        );
    }

    public TransactionReceipt withdraw(String idempotencyKey, CashActionRequest request) {
        Account customer = findAccountReadOnly(request.accountId());
        String vaultId = resolveVaultId(customer.getCurrency());
        // Customer Wallet Liability decreases (DEBIT), Bank Asset Vault decreases (CREDIT)
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.WITHDRAWAL,
                customer.getId(),
                vaultId,
                request.amount(),
                request.description() != null ? request.description() : "Cash withdrawal",
                true
        );
    }

    public TransactionReceipt transfer(String idempotencyKey, TransferRequest request) {
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.INTERNAL_TRANSFER,
                request.fromAccountId(),
                request.toAccountId(),
                request.amount(),
                request.description() != null ? request.description() : "Internal transfer",
                true
        );
    }

    /**
     * Saga Step 1: Reserve funds into the Escrow Suspense account while an external payment is in flight.
     */
    public TransactionReceipt reserveForPayment(String idempotencyKey, CashActionRequest request) {
        Account customer = findAccountReadOnly(request.accountId());
        String escrowId = resolveEscrowId(customer.getCurrency());
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.PAYMENT_RESERVE,
                customer.getId(),
                escrowId,
                request.amount(),
                request.description() != null ? request.description() : "Escrow reserve for external payment",
                true
        );
    }

    /**
     * Saga Step 3a: External rail confirmed payout -> settle from Escrow into Bank Vault.
     */
    public TransactionReceipt settlePayment(String idempotencyKey, CashActionRequest request) {
        Account customer = findAccountReadOnly(request.accountId());
        String escrowId = resolveEscrowId(customer.getCurrency());
        String vaultId = resolveVaultId(customer.getCurrency());
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.PAYMENT_SETTLE,
                escrowId,
                vaultId,
                request.amount(),
                request.description() != null ? request.description() : "External payment settled",
                true
        );
    }

    /**
     * Saga Step 3b: External rail failed -> compensating entry returns funds from Escrow back to Customer.
     */
    public TransactionReceipt compensatePayment(String idempotencyKey, CashActionRequest request) {
        Account customer = findAccountReadOnly(request.accountId());
        String escrowId = resolveEscrowId(customer.getCurrency());
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.PAYMENT_COMPENSATE,
                escrowId,
                customer.getId(),
                request.amount(),
                request.description() != null ? request.description() : "Saga compensating refund",
                true
        );
    }

    /**
     * Disburses a loan onto the General Ledger: DEBIT Loan Receivable Book (Asset +), CREDIT Customer Wallet (Liability +).
     */
    public TransactionReceipt disburseLoan(String idempotencyKey, String walletAccountId, BigDecimal amount, String description) {
        Account customer = findAccountReadOnly(walletAccountId);
        String loanBookId = resolveLoanBookId(customer.getCurrency());
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.LOAN_DISBURSEMENT,
                loanBookId,
                customer.getId(),
                amount,
                description,
                false
        );
    }

    /**
     * Repays a loan principal: DEBIT Customer Wallet (Liability -), CREDIT Loan Receivable Book (Asset -).
     */
    public TransactionReceipt repayLoan(String idempotencyKey, String walletAccountId, BigDecimal amount, String description) {
        Account customer = findAccountReadOnly(walletAccountId);
        String loanBookId = resolveLoanBookId(customer.getCurrency());
        return executeDoubleEntry(
                idempotencyKey,
                ReferenceType.LOAN_REPAYMENT,
                customer.getId(),
                loanBookId,
                amount,
                description,
                true
        );
    }

    @Transactional(readOnly = true)
    public AuditCheckResponse auditCheck() {
        BigDecimal totalDebits = normalize(ledgerLineRepository.sumAmountByEntryType(EntryType.DEBIT));
        BigDecimal totalCredits = normalize(ledgerLineRepository.sumAmountByEntryType(EntryType.CREDIT));
        BigDecimal vaultAssets = accountRepository.sumBalanceByType(AccountType.ASSET_CLEARING_VAULT);
        BigDecimal loanAssets = accountRepository.sumBalanceByType(AccountType.ASSET_LOAN_RECEIVABLE);
        BigDecimal totalAssets = normalize(vaultAssets.add(loanAssets));
        BigDecimal customerLiabilities = accountRepository.sumBalanceByType(AccountType.LIABILITY_CUSTOMER_WALLET);
        BigDecimal escrowLiabilities = accountRepository.sumBalanceByType(AccountType.LIABILITY_ESCROW_SUSPENSE);
        BigDecimal totalLiabilities = normalize(customerLiabilities.add(escrowLiabilities));

        return new AuditCheckResponse(
                totalDebits,
                totalCredits,
                totalDebits.compareTo(totalCredits) == 0,
                totalAssets,
                totalLiabilities,
                totalAssets.compareTo(totalLiabilities) == 0
        );
    }

    private TransactionReceipt executeDoubleEntry(String idempotencyKey,
                                                    ReferenceType referenceType,
                                                    String debitAccountId,
                                                    String creditAccountId,
                                                    BigDecimal rawAmount,
                                                    String description,
                                                    boolean requireSufficientDebitBalance) {
        validateInputs(idempotencyKey, debitAccountId, creditAccountId, rawAmount);
        BigDecimal amount = normalize(rawAmount);

        // Fast idempotency check before acquiring DB row locks
        var existing = journalEntryRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return buildReceipt(existing.get(), true);
        }

        try {
            return transactionTemplate.execute(status -> {
                // Re-check inside transaction in case another thread committed just before us
                var replay = journalEntryRepository.findByIdempotencyKey(idempotencyKey);
                if (replay.isPresent()) {
                    return buildReceipt(replay.get(), true);
                }

                // DEADLOCK PREVENTION: Always lock lower ID first, higher ID second
                String firstLockId = debitAccountId.compareTo(creditAccountId) < 0 ? debitAccountId : creditAccountId;
                String secondLockId = firstLockId.equals(debitAccountId) ? creditAccountId : debitAccountId;

                Account firstLocked = lockAccount(firstLockId);
                Account secondLocked = lockAccount(secondLockId);

                Account debitAccount = firstLocked.getId().equals(debitAccountId) ? firstLocked : secondLocked;
                Account creditAccount = firstLocked.getId().equals(creditAccountId) ? firstLocked : secondLocked;

                if (!debitAccount.getCurrency().equals(creditAccount.getCurrency())) {
                    throw new LedgerException("CURRENCY_MISMATCH",
                            "Accounts must share currency (" + debitAccount.getCurrency()
                                    + " vs " + creditAccount.getCurrency() + ")",
                            HttpStatus.BAD_REQUEST);
                }

                if (requireSufficientDebitBalance && debitAccount.getBalance().compareTo(amount) < 0) {
                    throw new LedgerException("INSUFFICIENT_FUNDS",
                            "Account " + debitAccount.getAccountNumber() + " has insufficient balance",
                            HttpStatus.UNPROCESSABLE_ENTITY);
                }

                BigDecimal debitAfter = debitAccount.applyLedgerEntry(EntryType.DEBIT, amount);
                BigDecimal creditAfter = creditAccount.applyLedgerEntry(EntryType.CREDIT, amount);

                JournalEntry journal = journalEntryRepository.save(
                        JournalEntry.posted(idempotencyKey, referenceType, description));

                LedgerLine debitLine = LedgerLine.of(journal.getId(), debitAccount.getId(), EntryType.DEBIT, amount, debitAfter);
                LedgerLine creditLine = LedgerLine.of(journal.getId(), creditAccount.getId(), EntryType.CREDIT, amount, creditAfter);
                ledgerLineRepository.saveAll(List.of(debitLine, creditLine));

                accountRepository.saveAll(List.of(debitAccount, creditAccount));
                outboxEventRepository.save(OutboxEvent.pending(
                        "JOURNAL_ENTRY",
                        journal.getId(),
                        referenceType.name() + "_POSTED",
                        serializePayload(journal, debitAccount.getId(), creditAccount.getId(), amount, debitAccount.getCurrency())
                ));

                return new TransactionReceipt(
                        journal.getId(),
                        journal.getIdempotencyKey(),
                        journal.getReferenceType(),
                        journal.getStatus(),
                        false,
                        List.of(LedgerLineResponse.from(debitLine), LedgerLineResponse.from(creditLine)),
                        journal.getCreatedAt()
                );
            });
        } catch (DataIntegrityViolationException ex) {
            // Concurrent duplicate request hit the UNIQUE(idempotency_key) safety net; return the winner's receipt
            JournalEntry winner = journalEntryRepository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> ex);
            return buildReceipt(winner, true);
        }
    }

    private void validateInputs(String idempotencyKey, String debitAccountId, String creditAccountId, BigDecimal amount) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new LedgerException("MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
        }
        if (debitAccountId.equals(creditAccountId)) {
            throw new LedgerException("SAME_ACCOUNT_TRANSFER",
                    "Source and destination accounts must differ", HttpStatus.BAD_REQUEST);
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new LedgerException("INVALID_AMOUNT",
                    "Transaction amount must be positive", HttpStatus.BAD_REQUEST);
        }
    }

    private Account findAccountReadOnly(String accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new LedgerException("ACCOUNT_NOT_FOUND",
                        "Account not found: " + accountId, HttpStatus.NOT_FOUND));
    }

    private Account lockAccount(String accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new LedgerException("ACCOUNT_NOT_FOUND",
                        "Account not found: " + accountId, HttpStatus.NOT_FOUND));
    }

    private String resolveVaultId(String currency) {
        String vaultId = VAULT_IDS_BY_CURRENCY.get(currency.toUpperCase());
        if (vaultId == null) {
            throw new LedgerException("UNSUPPORTED_CURRENCY",
                    "No clearing vault configured for currency: " + currency, HttpStatus.BAD_REQUEST);
        }
        return vaultId;
    }

    private String resolveEscrowId(String currency) {
        String escrowId = ESCROW_IDS_BY_CURRENCY.get(currency.toUpperCase());
        if (escrowId == null) {
            throw new LedgerException("UNSUPPORTED_CURRENCY",
                    "No escrow account configured for currency: " + currency, HttpStatus.BAD_REQUEST);
        }
        return escrowId;
    }

    private String resolveLoanBookId(String currency) {
        String loanBookId = LOAN_BOOK_IDS_BY_CURRENCY.get(currency.toUpperCase());
        if (loanBookId == null) {
            throw new LedgerException("UNSUPPORTED_CURRENCY",
                    "No loan receivable book configured for currency: " + currency, HttpStatus.BAD_REQUEST);
        }
        return loanBookId;
    }

    private TransactionReceipt buildReceipt(JournalEntry journal, boolean replay) {
        List<LedgerLineResponse> lines = ledgerLineRepository.findByJournalEntryIdOrderByCreatedAtAsc(journal.getId())
                .stream()
                .map(LedgerLineResponse::from)
                .toList();
        return new TransactionReceipt(
                journal.getId(),
                journal.getIdempotencyKey(),
                journal.getReferenceType(),
                journal.getStatus(),
                replay,
                lines,
                journal.getCreatedAt()
        );
    }

    private String serializePayload(JournalEntry journal, String debitAccountId, String creditAccountId,
                                    BigDecimal amount, String currency) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "journalEntryId", journal.getId(),
                    "referenceType", journal.getReferenceType().name(),
                    "debitAccountId", debitAccountId,
                    "creditAccountId", creditAccountId,
                    "amount", amount,
                    "currency", currency
            ));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload", e);
        }
    }

    private static BigDecimal normalize(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP);
    }
}

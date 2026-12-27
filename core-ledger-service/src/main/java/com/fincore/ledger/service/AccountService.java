package com.fincore.ledger.service;

import com.fincore.ledger.api.dto.LedgerDtos.AccountResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CreateAccountRequest;
import com.fincore.ledger.api.dto.LedgerDtos.LedgerLineResponse;
import com.fincore.ledger.domain.Account;
import com.fincore.ledger.domain.AccountType;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.repository.AccountRepository;
import com.fincore.ledger.repository.LedgerLineRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final LedgerLineRepository ledgerLineRepository;

    public AccountService(AccountRepository accountRepository, LedgerLineRepository ledgerLineRepository) {
        this.accountRepository = accountRepository;
        this.ledgerLineRepository = ledgerLineRepository;
    }

    @Transactional
    public AccountResponse openWallet(CreateAccountRequest request) {
        String accountNumber = "FC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        Account account = Account.openWallet(accountNumber, request.ownerName().trim(), request.currency());
        return AccountResponse.from(accountRepository.save(account));
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(String accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new LedgerException("ACCOUNT_NOT_FOUND",
                        "Account not found: " + accountId, HttpStatus.NOT_FOUND));
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listCustomerAccounts() {
        return accountRepository.findAll().stream()
                .filter(a -> a.getAccountType() == AccountType.LIABILITY_CUSTOMER_WALLET)
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listChartOfAccounts() {
        return accountRepository.findAll().stream()
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LedgerLineResponse> getStatement(String accountId) {
        if (!accountRepository.existsById(accountId)) {
            throw new LedgerException("ACCOUNT_NOT_FOUND",
                    "Account not found: " + accountId, HttpStatus.NOT_FOUND);
        }
        return ledgerLineRepository.findByAccountIdOrderByCreatedAtDesc(accountId).stream()
                .map(LedgerLineResponse::from)
                .toList();
    }
}

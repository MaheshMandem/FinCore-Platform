package com.fincore.ledger.api;

import com.fincore.ledger.api.dto.LedgerDtos.AccountResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CreateAccountRequest;
import com.fincore.ledger.api.dto.LedgerDtos.LedgerLineResponse;
import com.fincore.ledger.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Open customer wallets, inspect balances, and view immutable ledger statements")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a new customer wallet account")
    public AccountResponse openAccount(@Valid @RequestBody CreateAccountRequest request) {
        return accountService.openWallet(request);
    }

    @GetMapping
    @Operation(summary = "List all customer wallet accounts")
    public List<AccountResponse> listAccounts() {
        return accountService.listCustomerAccounts();
    }

    @GetMapping("/chart")
    @Operation(summary = "List full General Ledger Chart of Accounts (Vaults, Loan Books, Escrow, Wallets)")
    public List<AccountResponse> chartOfAccounts() {
        return accountService.listChartOfAccounts();
    }

    @GetMapping("/{accountId}")
    @Operation(summary = "Get account details and current balance")
    public AccountResponse getAccount(@PathVariable String accountId) {
        return accountService.getAccount(accountId);
    }

    @GetMapping("/{accountId}/statement")
    @Operation(summary = "Get append-only ledger statement for an account")
    public List<LedgerLineResponse> getStatement(@PathVariable String accountId) {
        return accountService.getStatement(accountId);
    }
}

package com.fincore.ledger.api;

import com.fincore.ledger.api.dto.KycLoanDtos.ApplyLoanRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.LoanResponse;
import com.fincore.ledger.service.LoanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/loans")
@Tag(name = "Credit & Loans", description = "Apply, disburse, and repay loans directly on the Double-Entry General Ledger")
public class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Apply for a loan (requires KYC VERIFIED customer)")
    public LoanResponse applyLoan(
            @Valid @RequestBody ApplyLoanRequest request,
            @RequestHeader(value = "X-Actor-Id", defaultValue = "customer") String actorId,
            @RequestHeader(value = "X-Actor-Role", defaultValue = "CUSTOMER") String actorRole,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId) {
        return loanService.applyLoan(request, actorId, actorRole, traceId);
    }

    @PostMapping("/{loanId}/disburse")
    @Operation(summary = "Disburse approved loan (DEBIT Loan Book Asset, CREDIT Customer Wallet)")
    public LoanResponse disburseLoan(
            @PathVariable String loanId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader(value = "X-Actor-Id", defaultValue = "loan-officer") String actorId,
            @RequestHeader(value = "X-Actor-Role", defaultValue = "COMPLIANCE_OFFICER") String actorRole,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId) {
        return loanService.disburseLoan(loanId, idempotencyKey, actorId, actorRole, traceId);
    }

    @PostMapping("/{loanId}/repay")
    @Operation(summary = "Repay disbursed loan (DEBIT Customer Wallet, CREDIT Loan Book Asset)")
    public LoanResponse repayLoan(
            @PathVariable String loanId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader(value = "X-Actor-Id", defaultValue = "customer") String actorId,
            @RequestHeader(value = "X-Actor-Role", defaultValue = "CUSTOMER") String actorRole,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId) {
        return loanService.repayLoan(loanId, idempotencyKey, actorId, actorRole, traceId);
    }

    @GetMapping
    @Operation(summary = "List all loans (for Compliance/Admin credit queue)")
    public List<LoanResponse> listAllLoans() {
        return loanService.listAll();
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "List all loans for a customer")
    public List<LoanResponse> listLoans(@PathVariable String customerId) {
        return loanService.listByCustomer(customerId);
    }
}

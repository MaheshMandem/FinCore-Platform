package com.fincore.ledger.api;

import com.fincore.ledger.api.dto.LedgerDtos.AuditCheckResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CashActionRequest;
import com.fincore.ledger.api.dto.LedgerDtos.TransactionReceipt;
import com.fincore.ledger.api.dto.LedgerDtos.TransferRequest;
import com.fincore.ledger.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Transactions & Ledger Audit", description = "Idempotent deposits, withdrawals, transfers, and live double-entry audit")
public class TransactionController {

    private final TransferService transferService;

    public TransactionController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping("/transactions/deposit")
    @Operation(summary = "Deposit funds into a customer wallet (Double-Entry: DEBIT Vault, CREDIT Wallet)")
    public TransactionReceipt deposit(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CashActionRequest request) {
        return transferService.deposit(idempotencyKey, request);
    }

    @PostMapping("/transactions/withdraw")
    @Operation(summary = "Withdraw funds from a customer wallet (Double-Entry: DEBIT Wallet, CREDIT Vault)")
    public TransactionReceipt withdraw(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CashActionRequest request) {
        return transferService.withdraw(idempotencyKey, request);
    }

    @PostMapping("/transactions/transfer")
    @Operation(summary = "Transfer funds between two wallets with deadlock-free locking and idempotency")
    public TransactionReceipt transfer(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        return transferService.transfer(idempotencyKey, request);
    }

    @PostMapping("/transactions/reserve")
    @Operation(summary = "Saga Step 1: Reserve wallet funds into Pending Escrow")
    public TransactionReceipt reserve(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CashActionRequest request) {
        return transferService.reserveForPayment(idempotencyKey, request);
    }

    @PostMapping("/transactions/settle")
    @Operation(summary = "Saga Step 3a: Settle Escrow funds into Clearing Vault")
    public TransactionReceipt settle(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CashActionRequest request) {
        return transferService.settlePayment(idempotencyKey, request);
    }

    @PostMapping("/transactions/compensate")
    @Operation(summary = "Saga Step 3b: Compensating refund from Escrow back to Customer Wallet")
    public TransactionReceipt compensate(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CashActionRequest request) {
        return transferService.compensatePayment(idempotencyKey, request);
    }

    @GetMapping("/ledger/audit-check")
    @Operation(summary = "Verify live double-entry invariant (Debits == Credits and Assets == Liabilities)")
    public AuditCheckResponse auditCheck() {
        return transferService.auditCheck();
    }
}

package com.fincore.ledger.service;

import com.fincore.ledger.api.dto.KycLoanDtos.ApplyLoanRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.LoanResponse;
import com.fincore.ledger.api.dto.LedgerDtos.TransactionReceipt;
import com.fincore.ledger.domain.Customer;
import com.fincore.ledger.domain.KycStatus;
import com.fincore.ledger.domain.Loan;
import com.fincore.ledger.domain.LoanStatus;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.repository.AccountRepository;
import com.fincore.ledger.repository.LoanRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class LoanService {

    private final LoanRepository loanRepository;
    private final CustomerService customerService;
    private final AccountRepository accountRepository;
    private final TransferService transferService;
    private final AuditService auditService;

    public LoanService(LoanRepository loanRepository,
                       CustomerService customerService,
                       AccountRepository accountRepository,
                       TransferService transferService,
                       AuditService auditService) {
        this.loanRepository = loanRepository;
        this.customerService = customerService;
        this.accountRepository = accountRepository;
        this.transferService = transferService;
        this.auditService = auditService;
    }

    @Transactional
    public LoanResponse applyLoan(ApplyLoanRequest request, String actorId, String actorRole, String traceId) {
        Customer customer = customerService.findCustomer(request.customerId());
        if (customer.getKycStatus() != KycStatus.VERIFIED) {
            throw new LedgerException("KYC_NOT_VERIFIED",
                    "Customer must complete KYC verification before applying for a loan",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (!accountRepository.existsById(request.walletAccountId())) {
            throw new LedgerException("ACCOUNT_NOT_FOUND",
                    "Wallet account not found: " + request.walletAccountId(), HttpStatus.NOT_FOUND);
        }

        Loan loan = loanRepository.save(Loan.apply(
                customer.getId(), request.walletAccountId(), request.currency(), request.principalAmount()));

        auditService.record(actorId, actorRole, "LOAN_APPLIED", "LOAN", loan.getId(),
                "principal=" + request.principalAmount() + " " + request.currency(), traceId);

        return LoanResponse.from(loan);
    }

    public LoanResponse disburseLoan(String loanId, String idempotencyKey,
                                     String actorId, String actorRole, String traceId) {
        Loan loan = findLoan(loanId);
        if (loan.getStatus() == LoanStatus.DISBURSED) {
            return LoanResponse.from(loan);
        }
        if (loan.getStatus() != LoanStatus.APPLIED) {
            throw new LedgerException("INVALID_LOAN_STATE",
                    "Only APPLIED loans can be disbursed", HttpStatus.CONFLICT);
        }

        Customer customer = customerService.findCustomer(loan.getCustomerId());
        if (customer.getKycStatus() != KycStatus.VERIFIED) {
            throw new LedgerException("KYC_NOT_VERIFIED",
                    "KYC must be VERIFIED before disbursement", HttpStatus.UNPROCESSABLE_ENTITY);
        }

        TransactionReceipt receipt = transferService.disburseLoan(
                idempotencyKey,
                loan.getWalletAccountId(),
                loan.getPrincipalAmount(),
                "Loan disbursement " + loan.getId()
        );

        loan.markDisbursed(receipt.journalEntryId());
        loan = loanRepository.save(loan);

        auditService.record(actorId, actorRole, "LOAN_DISBURSED", "LOAN", loan.getId(),
                "journal=" + receipt.journalEntryId() + ", amount=" + loan.getPrincipalAmount(), traceId);

        return LoanResponse.from(loan);
    }

    public LoanResponse repayLoan(String loanId, String idempotencyKey,
                                  String actorId, String actorRole, String traceId) {
        Loan loan = findLoan(loanId);
        if (loan.getStatus() == LoanStatus.REPAID) {
            return LoanResponse.from(loan);
        }
        if (loan.getStatus() != LoanStatus.DISBURSED) {
            throw new LedgerException("INVALID_LOAN_STATE",
                    "Only DISBURSED loans can be repaid", HttpStatus.CONFLICT);
        }

        TransactionReceipt receipt = transferService.repayLoan(
                idempotencyKey,
                loan.getWalletAccountId(),
                loan.getPrincipalAmount(),
                "Loan repayment " + loan.getId()
        );

        loan.markRepaid(receipt.journalEntryId());
        loan = loanRepository.save(loan);

        auditService.record(actorId, actorRole, "LOAN_REPAID", "LOAN", loan.getId(),
                "journal=" + receipt.journalEntryId() + ", amount=" + loan.getPrincipalAmount(), traceId);

        return LoanResponse.from(loan);
    }

    @Transactional(readOnly = true)
    public List<LoanResponse> listByCustomer(String customerId) {
        return loanRepository.findByCustomerIdOrderByCreatedAtDesc(customerId).stream()
                .map(LoanResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LoanResponse> listAll() {
        return loanRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(LoanResponse::from)
                .toList();
    }

    private Loan findLoan(String loanId) {
        return loanRepository.findById(loanId)
                .orElseThrow(() -> new LedgerException("LOAN_NOT_FOUND",
                        "Loan not found: " + loanId, HttpStatus.NOT_FOUND));
    }
}

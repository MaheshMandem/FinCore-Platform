package com.fincore.ledger;

import com.fincore.ledger.api.dto.KycLoanDtos.ApplyLoanRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.CustomerResponse;
import com.fincore.ledger.api.dto.KycLoanDtos.KycDecisionRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.LoanResponse;
import com.fincore.ledger.api.dto.KycLoanDtos.RegisterCustomerRequest;
import com.fincore.ledger.api.dto.LedgerDtos.AccountResponse;
import com.fincore.ledger.api.dto.LedgerDtos.AuditCheckResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CreateAccountRequest;
import com.fincore.ledger.domain.KycStatus;
import com.fincore.ledger.domain.LoanStatus;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.service.AccountService;
import com.fincore.ledger.service.AuditService;
import com.fincore.ledger.service.CustomerService;
import com.fincore.ledger.service.LoanService;
import com.fincore.ledger.service.TransferService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class KycLoanIntegrationTest {

    @Autowired
    private CustomerService customerService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private LoanService loanService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private AuditService auditService;

    @Test
    void kycGateMasksPiiAndLoanDisbursementRepaymentKeepLedgerBalanced() {
        String traceId = "trace-" + UUID.randomUUID();
        String email = "kyc." + UUID.randomUUID() + "@fincore.test";

        CustomerResponse customer = customerService.register(
                new RegisterCustomerRequest("Priya Sharma", email, "ABCDE1234F"),
                "cust-priya", "CUSTOMER", traceId
        );
        assertThat(customer.panMasked()).isEqualTo("ABCD****4F");
        assertThat(customer.kycStatus()).isEqualTo(KycStatus.PENDING);

        AccountResponse wallet = accountService.openWallet(new CreateAccountRequest("Priya Sharma", "INR"));

        // PENDING KYC customer must be blocked from applying for a loan
        assertThatThrownBy(() -> loanService.applyLoan(
                new ApplyLoanRequest(customer.id(), wallet.id(), "INR", new BigDecimal("10000.00")),
                customer.id(), "CUSTOMER", traceId))
                .isInstanceOf(LedgerException.class)
                .hasMessageContaining("KYC verification");

        // Compliance officer verifies KYC
        CustomerResponse verified = customerService.decideKyc(
                customer.id(),
                new KycDecisionRequest(KycStatus.VERIFIED, "PAN & Aadhaar verified"),
                "officer-1", "COMPLIANCE_OFFICER", traceId
        );
        assertThat(verified.kycStatus()).isEqualTo(KycStatus.VERIFIED);

        // Apply + Disburse 10,000 INR onto General Ledger
        LoanResponse applied = loanService.applyLoan(
                new ApplyLoanRequest(customer.id(), wallet.id(), "INR", new BigDecimal("10000.00")),
                customer.id(), "CUSTOMER", traceId
        );
        LoanResponse disbursed = loanService.disburseLoan(
                applied.id(), "loan-disb-" + UUID.randomUUID(), "officer-1", "COMPLIANCE_OFFICER", traceId
        );
        assertThat(disbursed.status()).isEqualTo(LoanStatus.DISBURSED);
        assertThat(accountService.getAccount(wallet.id()).balance()).isEqualByComparingTo("10000.0000");

        AuditCheckResponse afterDisburse = transferService.auditCheck();
        assertThat(afterDisburse.doubleEntryBalanced()).isTrue();
        assertThat(afterDisburse.accountingEquationBalanced()).isTrue();

        // Repay 10,000 INR back to Loan Book
        LoanResponse repaid = loanService.repayLoan(
                disbursed.id(), "loan-repay-" + UUID.randomUUID(), customer.id(), "CUSTOMER", traceId
        );
        assertThat(repaid.status()).isEqualTo(LoanStatus.REPAID);
        assertThat(accountService.getAccount(wallet.id()).balance()).isEqualByComparingTo("0.0000");

        AuditCheckResponse afterRepay = transferService.auditCheck();
        assertThat(afterRepay.doubleEntryBalanced()).isTrue();
        assertThat(afterRepay.accountingEquationBalanced()).isTrue();

        assertThat(auditService.recentLogs())
                .anyMatch(log -> traceId.equals(log.getTraceId()) && "LOAN_DISBURSED".equals(log.getAction()));
    }
}

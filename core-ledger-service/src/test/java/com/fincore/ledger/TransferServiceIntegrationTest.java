package com.fincore.ledger;

import com.fincore.ledger.api.dto.LedgerDtos.AccountResponse;
import com.fincore.ledger.api.dto.LedgerDtos.AuditCheckResponse;
import com.fincore.ledger.api.dto.LedgerDtos.CashActionRequest;
import com.fincore.ledger.api.dto.LedgerDtos.CreateAccountRequest;
import com.fincore.ledger.api.dto.LedgerDtos.TransactionReceipt;
import com.fincore.ledger.api.dto.LedgerDtos.TransferRequest;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.repository.OutboxEventRepository;
import com.fincore.ledger.service.AccountService;
import com.fincore.ledger.service.TransferService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TransferServiceIntegrationTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Test
    void doubleEntryDepositTransferAndWithdrawKeepLedgerBalanced() {
        AccountResponse alice = accountService.openWallet(new CreateAccountRequest("Alice", "INR"));
        AccountResponse bob = accountService.openWallet(new CreateAccountRequest("Bob", "INR"));

        TransactionReceipt depositReceipt = transferService.deposit(
                "dep-" + UUID.randomUUID(),
                new CashActionRequest(alice.id(), new BigDecimal("1000.00"), "Salary credit")
        );
        assertThat(depositReceipt.idempotentReplay()).isFalse();
        assertThat(depositReceipt.lines()).hasSize(2);
        assertThat(outboxEventRepository.findByAggregateId(depositReceipt.journalEntryId())).hasSize(1);

        transferService.transfer(
                "tx-" + UUID.randomUUID(),
                new TransferRequest(alice.id(), bob.id(), new BigDecimal("300.00"), "Rent split")
        );

        transferService.withdraw(
                "wd-" + UUID.randomUUID(),
                new CashActionRequest(alice.id(), new BigDecimal("200.00"), "ATM withdrawal")
        );

        assertThat(accountService.getAccount(alice.id()).balance()).isEqualByComparingTo("500.0000");
        assertThat(accountService.getAccount(bob.id()).balance()).isEqualByComparingTo("300.0000");
        assertThat(accountService.getStatement(alice.id())).hasSize(3);

        AuditCheckResponse audit = transferService.auditCheck();
        assertThat(audit.doubleEntryBalanced()).isTrue();
        assertThat(audit.accountingEquationBalanced()).isTrue();
    }

    @Test
    void idempotencyKeyPreventsDuplicateChargesOnRetry() {
        AccountResponse alice = accountService.openWallet(new CreateAccountRequest("Alice Retry", "INR"));
        AccountResponse bob = accountService.openWallet(new CreateAccountRequest("Bob Retry", "INR"));

        transferService.deposit("dep-" + UUID.randomUUID(),
                new CashActionRequest(alice.id(), new BigDecimal("500.00"), "Initial"));

        String sameKey = "retry-key-" + UUID.randomUUID();
        TransactionReceipt first = transferService.transfer(sameKey,
                new TransferRequest(alice.id(), bob.id(), new BigDecimal("100.00"), "Order #42"));

        for (int i = 0; i < 4; i++) {
            TransactionReceipt replay = transferService.transfer(sameKey,
                    new TransferRequest(alice.id(), bob.id(), new BigDecimal("100.00"), "Order #42"));
            assertThat(replay.idempotentReplay()).isTrue();
            assertThat(replay.journalEntryId()).isEqualTo(first.journalEntryId());
        }

        assertThat(accountService.getAccount(alice.id()).balance()).isEqualByComparingTo("400.0000");
        assertThat(accountService.getAccount(bob.id()).balance()).isEqualByComparingTo("100.0000");
    }

    @Test
    void insufficientFundsAndCurrencyMismatchAreRejectedCleanly() {
        AccountResponse inrWallet = accountService.openWallet(new CreateAccountRequest("User INR", "INR"));
        AccountResponse usdWallet = accountService.openWallet(new CreateAccountRequest("User USD", "USD"));

        transferService.deposit("dep-" + UUID.randomUUID(),
                new CashActionRequest(inrWallet.id(), new BigDecimal("50.00"), "Small topup"));

        assertThatThrownBy(() -> transferService.withdraw("wd-" + UUID.randomUUID(),
                new CashActionRequest(inrWallet.id(), new BigDecimal("100.00"), "Overdraft attempt")))
                .isInstanceOf(LedgerException.class)
                .hasMessageContaining("insufficient balance");

        assertThatThrownBy(() -> transferService.transfer("fx-" + UUID.randomUUID(),
                new TransferRequest(inrWallet.id(), usdWallet.id(), new BigDecimal("10.00"), "Cross-currency")))
                .isInstanceOf(LedgerException.class)
                .hasMessageContaining("same".replace("same", "currency"));

        assertThat(accountService.getAccount(inrWallet.id()).balance()).isEqualByComparingTo("50.0000");
    }

    @Test
    void fiftyConcurrentBidirectionalTransfersNeverDeadlockOrLoseMoney() throws Exception {
        AccountResponse accountA = accountService.openWallet(new CreateAccountRequest("Concurrent A", "INR"));
        AccountResponse accountB = accountService.openWallet(new CreateAccountRequest("Concurrent B", "INR"));

        BigDecimal initialPerAccount = new BigDecimal("5000.00");
        transferService.deposit("seed-a-" + UUID.randomUUID(),
                new CashActionRequest(accountA.id(), initialPerAccount, "Seed A"));
        transferService.deposit("seed-b-" + UUID.randomUUID(),
                new CashActionRequest(accountB.id(), initialPerAccount, "Seed B"));

        int threadCount = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch startGun = new CountDownLatch(1);
        List<Future<TransactionReceipt>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                startGun.await();
                // Half transfer A -> B, half transfer B -> A simultaneously (classic deadlock trigger!)
                boolean aToB = (index % 2 == 0);
                String from = aToB ? accountA.id() : accountB.id();
                String to = aToB ? accountB.id() : accountA.id();
                return transferService.transfer(
                        "conc-" + index + "-" + UUID.randomUUID(),
                        new TransferRequest(from, to, new BigDecimal("10.00"), "Stress test #" + index)
                );
            }));
        }

        ready.await();
        startGun.countDown();

        for (Future<TransactionReceipt> future : futures) {
            TransactionReceipt receipt = future.get();
            assertThat(receipt.status()).isEqualTo("POSTED");
        }
        pool.shutdown();

        BigDecimal finalA = accountService.getAccount(accountA.id()).balance();
        BigDecimal finalB = accountService.getAccount(accountB.id()).balance();

        // Conservation of money: 25 * 10 A->B and 25 * 10 B->A => exact total preserved
        assertThat(finalA).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(finalB).isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertThat(finalA.add(finalB)).isEqualByComparingTo("10000.0000");

        AuditCheckResponse audit = transferService.auditCheck();
        assertThat(audit.doubleEntryBalanced()).isTrue();
        assertThat(audit.accountingEquationBalanced()).isTrue();
    }

    @Test
    void escrowReserveSettleAndCompensateKeepAssetsEqualLiabilities() {
        AccountResponse user = accountService.openWallet(new CreateAccountRequest("Saga Escrow User", "INR"));
        transferService.deposit("esc-dep-" + UUID.randomUUID(),
                new CashActionRequest(user.id(), new BigDecimal("1000.00"), "Seed"));

        // Step 1: Reserve 400 -> User=600, Escrow=400, Assets=1000, Liabilities=1000
        transferService.reserveForPayment("esc-res-1-" + UUID.randomUUID(),
                new CashActionRequest(user.id(), new BigDecimal("400.00"), "Payout 1"));
        assertThat(accountService.getAccount(user.id()).balance()).isEqualByComparingTo("600.0000");
        assertThat(transferService.auditCheck().accountingEquationBalanced()).isTrue();

        // Step 3a: Settle 400 -> User=600, Escrow=0, Vault=600
        transferService.settlePayment("esc-set-1-" + UUID.randomUUID(),
                new CashActionRequest(user.id(), new BigDecimal("400.00"), "Settled 1"));
        assertThat(transferService.auditCheck().accountingEquationBalanced()).isTrue();

        // Step 1 + 3b: Reserve 250 then Compensate -> User restored to 600
        transferService.reserveForPayment("esc-res-2-" + UUID.randomUUID(),
                new CashActionRequest(user.id(), new BigDecimal("250.00"), "Payout 2"));
        assertThat(accountService.getAccount(user.id()).balance()).isEqualByComparingTo("350.0000");

        transferService.compensatePayment("esc-comp-2-" + UUID.randomUUID(),
                new CashActionRequest(user.id(), new BigDecimal("250.00"), "Rail outage refund"));
        assertThat(accountService.getAccount(user.id()).balance()).isEqualByComparingTo("600.0000");

        AuditCheckResponse audit = transferService.auditCheck();
        assertThat(audit.doubleEntryBalanced()).isTrue();
        assertThat(audit.accountingEquationBalanced()).isTrue();
    }
}

package com.fincore.payment;

import com.fincore.payment.api.PaymentDtos.CreatePaymentRequest;
import com.fincore.payment.api.PaymentDtos.PaymentResponse;
import com.fincore.payment.client.ChaosMode;
import com.fincore.payment.client.LedgerRestClient;
import com.fincore.payment.client.MockBankRailClient;
import com.fincore.payment.client.RiskScoringClient;
import com.fincore.payment.client.RiskScoringClient.RiskDecision;
import com.fincore.payment.domain.DeadLetterEvent;
import com.fincore.payment.domain.SagaState;
import com.fincore.payment.exception.PaymentException;
import com.fincore.payment.repository.DeadLetterEventRepository;
import com.fincore.payment.service.PaymentSagaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "fincore.kafka.enabled=true",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 1, topics = { "ledger.events", "ledger.events.DLT" })
class PaymentSagaIntegrationTest {

    @Autowired
    private PaymentSagaService paymentSagaService;

    @Autowired
    private MockBankRailClient mockBankRailClient;

    @Autowired
    private DeadLetterEventRepository dlqRepository;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @MockBean
    private LedgerRestClient ledgerRestClient;

    @MockBean
    private RiskScoringClient riskScoringClient;

    @BeforeEach
    void resetState() {
        mockBankRailClient.setChaosMode(ChaosMode.NONE);
        mockBankRailClient.resetCircuitBreaker();
        when(ledgerRestClient.reserve(anyString(), anyString(), any(), anyString())).thenReturn("j-res-1");
        when(ledgerRestClient.settle(anyString(), anyString(), any(), anyString())).thenReturn("j-set-1");
        when(ledgerRestClient.compensate(anyString(), anyString(), any(), anyString())).thenReturn("j-comp-1");
        when(riskScoringClient.evaluate(anyString(), anyString(), any(), anyString()))
                .thenReturn(new RiskDecision("APPROVE", 0.05, List.of("Within baseline"), null));
    }

    @Test
    void happyPathReservesAndSettlesAndReplaysIdempotently() {
        String key = "pay-ok-" + UUID.randomUUID();
        CreatePaymentRequest req = new CreatePaymentRequest("acc-1", "IN99HDFC0001", "INR", new BigDecimal("250.00"));

        PaymentResponse first = paymentSagaService.initiatePayout(key, req);
        assertThat(first.state()).isEqualTo(SagaState.SETTLED);
        assertThat(first.idempotentReplay()).isFalse();
        assertThat(first.circuitBreakerState()).isEqualTo("CLOSED");

        PaymentResponse replay = paymentSagaService.initiatePayout(key, req);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.sagaId()).isEqualTo(first.sagaId());

        verify(ledgerRestClient, times(1)).reserve(key + "-RESERVE", "acc-1", new BigDecimal("250.00"),
                "Saga " + first.sagaId() + " reserve for IN99HDFC0001");
        verify(ledgerRestClient, times(1)).settle(key + "-SETTLE", "acc-1", new BigDecimal("250.00"),
                "Saga " + first.sagaId() + " settled");
    }

    @Test
    void partnerOutageTriggersAutoCompensationAndTripsCircuitBreakerOpen() {
        mockBankRailClient.setChaosMode(ChaosMode.ERROR_503);

        // minimumNumberOfCalls=3 -> 3 failing payouts trip the Resilience4j Circuit Breaker OPEN
        for (int i = 0; i < 3; i++) {
            String key = "pay-fail-" + i + "-" + UUID.randomUUID();
            PaymentResponse res = paymentSagaService.initiatePayout(key,
                    new CreatePaymentRequest("acc-2", "IN99SBI0002", "INR", new BigDecimal("100.00")));
            assertThat(res.state()).isEqualTo(SagaState.COMPENSATED);
            assertThat(res.settlementJournalId()).isEqualTo("j-comp-1");
        }

        assertThat(mockBankRailClient.getCircuitBreakerState()).isEqualTo("OPEN");

        // Next call fails fast via OPEN circuit breaker and still auto-compensates
        String fastFailKey = "pay-open-" + UUID.randomUUID();
        PaymentResponse openRes = paymentSagaService.initiatePayout(fastFailKey,
                new CreatePaymentRequest("acc-2", "IN99SBI0002", "INR", new BigDecimal("100.00")));
        assertThat(openRes.state()).isEqualTo(SagaState.COMPENSATED);
        assertThat(openRes.circuitBreakerState()).isEqualTo("OPEN");
    }

    @Test
    void poisonPillEventRoutesToDeadLetterStorage() throws Exception {
        kafkaTemplate.send("ledger.events", "poison-key", "POISON_MALFORMED_EVENT").get();

        List<DeadLetterEvent> dlqItems = List.of();
        for (int i = 0; i < 30; i++) {
            dlqItems = dlqRepository.findByReplayedFalseOrderByCreatedAtAsc();
            if (!dlqItems.isEmpty()) {
                break;
            }
            Thread.sleep(250);
        }

        assertThat(dlqItems).isNotEmpty();
        assertThat(dlqItems.get(0).getPayload()).contains("POISON_MALFORMED_EVENT");
    }

    @Test
    void fraudGateBlocksWatchlistAndPausesManualReviewUntilDecided() {
        when(riskScoringClient.evaluate(anyString(), anyString(), any(), anyString()))
                .thenReturn(new RiskDecision("BLOCK", 0.99, List.of("Watchlist RISK-"), null));

        assertThatThrownBy(() -> paymentSagaService.initiatePayout(
                "fraud-blk-" + UUID.randomUUID(),
                new CreatePaymentRequest("acc-3", "RISK-999", "INR", new BigDecimal("500.00"))))
                .isInstanceOf(PaymentException.class)
                .hasMessageContaining("blocked by risk engine");

        when(riskScoringClient.evaluate(anyString(), anyString(), any(), anyString()))
                .thenReturn(new RiskDecision("MANUAL_REVIEW", 0.68, List.of("High amount"), "rev-1"));

        PaymentResponse paused = paymentSagaService.initiatePayout(
                "fraud-rev-" + UUID.randomUUID(),
                new CreatePaymentRequest("acc-3", "IN99HDFC0009", "INR", new BigDecimal("30000.00")));
        assertThat(paused.state()).isEqualTo(SagaState.PENDING_REVIEW);

        PaymentResponse approved = paymentSagaService.resolveManualReview(paused.sagaId(), true);
        assertThat(approved.state()).isEqualTo(SagaState.SETTLED);
    }
}

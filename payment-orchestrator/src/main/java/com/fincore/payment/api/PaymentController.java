package com.fincore.payment.api;

import com.fincore.payment.api.PaymentDtos.ChaosStatusResponse;
import com.fincore.payment.api.PaymentDtos.CreatePaymentRequest;
import com.fincore.payment.api.PaymentDtos.DlqItemResponse;
import com.fincore.payment.api.PaymentDtos.DlqReplayResponse;
import com.fincore.payment.api.PaymentDtos.PaymentResponse;
import com.fincore.payment.client.ChaosMode;
import com.fincore.payment.client.MockBankRailClient;
import com.fincore.payment.domain.DeadLetterEvent;
import com.fincore.payment.repository.DeadLetterEventRepository;
import com.fincore.payment.service.PaymentSagaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payment Saga Orchestrator", description = "Interbank payouts, Chaos/Circuit Breaker controls, and Dead-Letter Queue replay")
public class PaymentController {

    private final PaymentSagaService paymentSagaService;
    private final MockBankRailClient mockBankRailClient;
    private final DeadLetterEventRepository dlqRepository;

    public PaymentController(PaymentSagaService paymentSagaService,
                             MockBankRailClient mockBankRailClient,
                             DeadLetterEventRepository dlqRepository) {
        this.paymentSagaService = paymentSagaService;
        this.mockBankRailClient = mockBankRailClient;
        this.dlqRepository = dlqRepository;
    }

    @PostMapping
    @Operation(summary = "Initiate external payout Saga (Reserve -> Bank Rail -> Settle or Auto-Compensate)")
    public PaymentResponse initiatePayment(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequest request) {
        return paymentSagaService.initiatePayout(idempotencyKey, request);
    }

    @GetMapping
    @Operation(summary = "List recent external payout Sagas")
    public List<PaymentResponse> listPayments() {
        return paymentSagaService.listRecentSagas();
    }

    @GetMapping("/{sagaId}")
    @Operation(summary = "Inspect Saga status and journal references")
    public PaymentResponse getSaga(@PathVariable String sagaId) {
        return paymentSagaService.getSaga(sagaId);
    }

    @PostMapping("/{sagaId}/review-decision")
    @Operation(summary = "Approve or reject a payment Saga paused in PENDING_REVIEW")
    public PaymentResponse reviewDecision(@PathVariable String sagaId, @RequestParam boolean approved) {
        return paymentSagaService.resolveManualReview(sagaId, approved);
    }

    @PostMapping("/chaos")
    @Operation(summary = "Toggle simulated partner bank failure mode (NONE, ERROR_503, TIMEOUT)")
    public ChaosStatusResponse setChaos(@RequestParam ChaosMode mode,
                                        @RequestParam(defaultValue = "false") boolean resetBreaker) {
        mockBankRailClient.setChaosMode(mode);
        if (resetBreaker) {
            mockBankRailClient.resetCircuitBreaker();
        }
        return new ChaosStatusResponse(mockBankRailClient.getChaosMode(), mockBankRailClient.getCircuitBreakerState());
    }

    @GetMapping("/chaos")
    @Operation(summary = "Inspect current chaos mode and Resilience4j Circuit Breaker state")
    public ChaosStatusResponse getChaos() {
        return new ChaosStatusResponse(mockBankRailClient.getChaosMode(), mockBankRailClient.getCircuitBreakerState());
    }

    @GetMapping("/dlq")
    @Operation(summary = "List unreplayed Dead-Letter Queue events")
    public List<DlqItemResponse> listDlq() {
        return dlqRepository.findByReplayedFalseOrderByCreatedAtAsc().stream()
                .map(DlqItemResponse::from)
                .toList();
    }

    @PostMapping("/dlq/replay")
    @Operation(summary = "Mark pending Dead-Letter events as replayed after investigation")
    public DlqReplayResponse replayDlq() {
        List<DeadLetterEvent> pending = dlqRepository.findByReplayedFalseOrderByCreatedAtAsc();
        pending.forEach(DeadLetterEvent::markReplayed);
        dlqRepository.saveAll(pending);
        return new DlqReplayResponse(pending.size());
    }
}

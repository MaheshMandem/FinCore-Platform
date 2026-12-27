package com.fincore.payment.service;

import com.fincore.payment.api.PaymentDtos.CreatePaymentRequest;
import com.fincore.payment.api.PaymentDtos.PaymentResponse;
import com.fincore.payment.client.LedgerRestClient;
import com.fincore.payment.client.MockBankRailClient;
import com.fincore.payment.client.MockBankRailClient.RailResult;
import com.fincore.payment.client.RiskScoringClient;
import com.fincore.payment.client.RiskScoringClient.RiskDecision;
import com.fincore.payment.domain.PaymentSaga;
import com.fincore.payment.domain.SagaState;
import com.fincore.payment.exception.PaymentException;
import com.fincore.payment.repository.PaymentSagaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Orchestrates external payout Sagas:
 * 0. Pre-flight Fraud & Velocity Check (Python Risk Service)
 * 1. Reserve funds in Core Ledger (Customer -> Escrow)
 * 2. Dispatch payout via Resilience4j-protected External Bank Rail
 * 3a. Settle (Escrow -> Bank Vault) on success
 * 3b. Compensate (Escrow -> Customer) on failure so zero money is ever stranded!
 */
@Service
public class PaymentSagaService {

    private final PaymentSagaRepository sagaRepository;
    private final LedgerRestClient ledgerRestClient;
    private final MockBankRailClient mockBankRailClient;
    private final RiskScoringClient riskScoringClient;

    public PaymentSagaService(PaymentSagaRepository sagaRepository,
                              LedgerRestClient ledgerRestClient,
                              MockBankRailClient mockBankRailClient,
                              RiskScoringClient riskScoringClient) {
        this.sagaRepository = sagaRepository;
        this.ledgerRestClient = ledgerRestClient;
        this.mockBankRailClient = mockBankRailClient;
        this.riskScoringClient = riskScoringClient;
    }

    public PaymentResponse initiatePayout(String idempotencyKey, CreatePaymentRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new PaymentException("MISSING_IDEMPOTENCY_KEY",
                    "Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
        }

        var existing = sagaRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return PaymentResponse.from(existing.get(), true, mockBankRailClient.getCircuitBreakerState());
        }

        PaymentSaga saga = sagaRepository.save(PaymentSaga.initiated(
                idempotencyKey,
                request.sourceAccountId(),
                request.beneficiaryIban(),
                request.currency(),
                request.amount()
        ));

        // Step 0: Real-time Fraud Gate
        RiskDecision risk = riskScoringClient.evaluate(
                request.sourceAccountId(), request.beneficiaryIban(), request.amount(), request.currency());
        String reasonsText = risk.reasons() != null ? String.join("; ", risk.reasons()) : "";

        if ("BLOCK".equalsIgnoreCase(risk.decision())) {
            saga.markBlockedFraud("Blocked by fraud engine: " + reasonsText);
            saga = sagaRepository.save(saga);
            throw new PaymentException("FRAUD_BLOCKED",
                    "Payment blocked by risk engine: " + reasonsText, HttpStatus.UNPROCESSABLE_ENTITY);
        }

        // Step 1: Reserve funds in Core Ledger Escrow (Customer -> Escrow)
        String reserveJournalId;
        try {
            reserveJournalId = ledgerRestClient.reserve(
                    idempotencyKey + "-RESERVE",
                    request.sourceAccountId(),
                    request.amount(),
                    "Saga " + saga.getId() + " reserve for " + request.beneficiaryIban()
            );
        } catch (RuntimeException ex) {
            // Do not leave an orphaned INITIATED row if reserve is rejected (e.g. 422 INSUFFICIENT_FUNDS)
            sagaRepository.deleteById(saga.getId());
            throw ex;
        }

        if ("MANUAL_REVIEW".equalsIgnoreCase(risk.decision())) {
            saga.markPendingReview(reserveJournalId, "Held for compliance review: " + reasonsText);
            saga = sagaRepository.save(saga);
            return PaymentResponse.from(saga, false, mockBankRailClient.getCircuitBreakerState());
        }

        saga.markReserved(reserveJournalId);
        saga = sagaRepository.save(saga);
        return executeRailAndFinalize(saga);
    }

    public PaymentResponse resolveManualReview(String sagaId, boolean approved) {
        PaymentSaga saga = sagaRepository.findById(sagaId)
                .orElseThrow(() -> new PaymentException("SAGA_NOT_FOUND",
                        "Payment saga not found: " + sagaId, HttpStatus.NOT_FOUND));
        if (saga.getState() != SagaState.PENDING_REVIEW) {
            throw new PaymentException("INVALID_SAGA_STATE",
                    "Saga is not in PENDING_REVIEW state", HttpStatus.CONFLICT);
        }
        if (!approved) {
            String compId = ledgerRestClient.compensate(
                    saga.getIdempotencyKey() + "-COMPENSATE",
                    saga.getSourceAccountId(),
                    saga.getAmount(),
                    "Saga " + saga.getId() + " rejected during compliance review"
            );
            saga.markCompensated(compId, "Rejected during compliance review");
            saga = sagaRepository.save(saga);
            return PaymentResponse.from(saga, false, mockBankRailClient.getCircuitBreakerState());
        }
        return executeRailAndFinalize(saga);
    }

    private PaymentResponse executeRailAndFinalize(PaymentSaga saga) {
        RailResult railResult = mockBankRailClient.dispatchPayout(
                saga.getId(),
                saga.getBeneficiaryIban(),
                saga.getAmount(),
                saga.getCurrency()
        );

        if (railResult.success()) {
            String settleJournalId = ledgerRestClient.settle(
                    saga.getIdempotencyKey() + "-SETTLE",
                    saga.getSourceAccountId(),
                    saga.getAmount(),
                    "Saga " + saga.getId() + " settled"
            );
            saga.markSettled(settleJournalId);
        } else {
            String compensateJournalId = ledgerRestClient.compensate(
                    saga.getIdempotencyKey() + "-COMPENSATE",
                    saga.getSourceAccountId(),
                    saga.getAmount(),
                    "Saga " + saga.getId() + " auto-compensation: " + railResult.message()
            );
            saga.markCompensated(compensateJournalId, railResult.message());
        }

        saga = sagaRepository.save(saga);
        return PaymentResponse.from(saga, false, mockBankRailClient.getCircuitBreakerState());
    }

    public PaymentResponse getSaga(String sagaId) {
        PaymentSaga saga = sagaRepository.findById(sagaId)
                .orElseThrow(() -> new PaymentException("SAGA_NOT_FOUND",
                        "Payment saga not found: " + sagaId, HttpStatus.NOT_FOUND));
        return PaymentResponse.from(saga, false, mockBankRailClient.getCircuitBreakerState());
    }

    public java.util.List<PaymentResponse> listRecentSagas() {
        String cbState = mockBankRailClient.getCircuitBreakerState();
        return sagaRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(saga -> PaymentResponse.from(saga, false, cbState))
                .toList();
    }
}

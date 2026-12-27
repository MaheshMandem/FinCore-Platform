package com.fincore.payment.api;

import com.fincore.payment.client.ChaosMode;
import com.fincore.payment.domain.DeadLetterEvent;
import com.fincore.payment.domain.PaymentSaga;
import com.fincore.payment.domain.SagaState;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.time.Instant;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record CreatePaymentRequest(
            @NotBlank(message = "sourceAccountId is required")
            String sourceAccountId,
            @NotBlank(message = "beneficiaryIban is required")
            String beneficiaryIban,
            @NotBlank(message = "currency is required")
            @Pattern(regexp = "INR|USD", message = "Supported currencies: INR, USD")
            String currency,
            @NotNull(message = "amount is required")
            @DecimalMin(value = "0.01", message = "amount must be >= 0.01")
            BigDecimal amount
    ) {}

    public record PaymentResponse(
            String sagaId,
            String idempotencyKey,
            String sourceAccountId,
            String beneficiaryIban,
            String currency,
            BigDecimal amount,
            SagaState state,
            String failureReason,
            String reserveJournalId,
            String settlementJournalId,
            boolean idempotentReplay,
            String circuitBreakerState,
            Instant updatedAt
    ) {
        public static PaymentResponse from(PaymentSaga saga, boolean replay, String circuitBreakerState) {
            return new PaymentResponse(
                    saga.getId(),
                    saga.getIdempotencyKey(),
                    saga.getSourceAccountId(),
                    saga.getBeneficiaryIban(),
                    saga.getCurrency(),
                    saga.getAmount(),
                    saga.getState(),
                    saga.getFailureReason(),
                    saga.getReserveJournalId(),
                    saga.getSettlementJournalId(),
                    replay,
                    circuitBreakerState,
                    saga.getUpdatedAt()
            );
        }
    }

    public record ChaosStatusResponse(ChaosMode chaosMode, String circuitBreakerState) {}

    public record DlqItemResponse(
            String id,
            String topic,
            String payload,
            String errorReason,
            boolean replayed,
            Instant createdAt
    ) {
        public static DlqItemResponse from(DeadLetterEvent e) {
            return new DlqItemResponse(e.getId(), e.getTopic(), e.getPayload(),
                    e.getErrorReason(), e.isReplayed(), e.getCreatedAt());
        }
    }

    public record DlqReplayResponse(int replayedCount) {}
}

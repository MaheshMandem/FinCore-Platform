package com.fincore.payment.client;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Simulated external clearing rail (UPI / ACH / SWIFT) guarded by Resilience4j.
 *
 * WHY IN A BANK: If a partner bank goes down, Retry absorbs brief network blips while the
 * Circuit Breaker stops hammering the dead partner and protects our thread pool.
 */
@Component
public class MockBankRailClient {

    private final AtomicReference<ChaosMode> chaosMode = new AtomicReference<>(ChaosMode.NONE);
    private final CircuitBreakerRegistry circuitBreakerRegistry;

    public MockBankRailClient(CircuitBreakerRegistry circuitBreakerRegistry) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
    }

    public record RailResult(boolean success, String message) {}

    public static class BankRailException extends RuntimeException {
        public BankRailException(String message) {
            super(message);
        }
    }

    @CircuitBreaker(name = "bankRail", fallbackMethod = "onRailFailure")
    @Retry(name = "bankRail")
    public RailResult dispatchPayout(String sagaId, String beneficiaryIban, BigDecimal amount, String currency) {
        ChaosMode mode = chaosMode.get();
        if (mode == ChaosMode.ERROR_503) {
            throw new BankRailException("Partner bank returned HTTP 503 Service Unavailable");
        }
        if (mode == ChaosMode.TIMEOUT) {
            throw new BankRailException("Partner bank rail timed out after 3000ms");
        }
        return new RailResult(true, "Partner rail accepted payout for saga " + sagaId);
    }

    @SuppressWarnings("unused")
    private RailResult onRailFailure(String sagaId, String beneficiaryIban, BigDecimal amount,
                                     String currency, Throwable ex) {
        return new RailResult(false, ex.getMessage());
    }

    public void setChaosMode(ChaosMode mode) {
        this.chaosMode.set(mode);
    }

    public ChaosMode getChaosMode() {
        return this.chaosMode.get();
    }

    public String getCircuitBreakerState() {
        return circuitBreakerRegistry.circuitBreaker("bankRail").getState().name();
    }

    public void resetCircuitBreaker() {
        circuitBreakerRegistry.circuitBreaker("bankRail").reset();
    }
}

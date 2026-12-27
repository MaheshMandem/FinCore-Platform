package com.fincore.ledger.messaging;

import com.fincore.ledger.domain.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Fallback publisher for zero-Docker dev mode when Kafka is disabled.
 */
@Component
@ConditionalOnProperty(name = "fincore.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingLedgerEventPublisher implements LedgerEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingLedgerEventPublisher.class);

    @Override
    public void publish(OutboxEvent event) {
        log.debug("Dev-mode outbox event [type={}, aggregateId={}]: {}",
                event.getEventType(), event.getAggregateId(), event.getPayload());
    }
}

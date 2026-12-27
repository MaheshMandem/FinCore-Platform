package com.fincore.ledger.messaging;

import com.fincore.ledger.domain.OutboxEvent;

public interface LedgerEventPublisher {
    void publish(OutboxEvent event);
}

package com.fincore.ledger.messaging;

import com.fincore.ledger.domain.OutboxEvent;
import com.fincore.ledger.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Polls PENDING outbox rows and forwards them reliably to Kafka.
 * WHY IN A BANK: Guarantees at-least-once event delivery even if Kafka temporarily restarts.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository outboxEventRepository;
    private final LedgerEventPublisher eventPublisher;

    public OutboxPublisher(OutboxEventRepository outboxEventRepository, LedgerEventPublisher eventPublisher) {
        this.outboxEventRepository = outboxEventRepository;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public int publishPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByStatusOrderByCreatedAtAsc("PENDING");
        int publishedCount = 0;
        for (OutboxEvent event : pending) {
            try {
                eventPublisher.publish(event);
                event.markPublished();
                outboxEventRepository.save(event);
                publishedCount++;
            } catch (Exception ex) {
                log.warn("Outbox publish failed for event {} (will retry): {}", event.getId(), ex.getMessage());
                break; // Preserve ordering for this batch
            }
        }
        return publishedCount;
    }
}

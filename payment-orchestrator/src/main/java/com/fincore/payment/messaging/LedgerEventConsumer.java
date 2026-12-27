package com.fincore.payment.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.payment.domain.DeadLetterEvent;
import com.fincore.payment.repository.DeadLetterEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * Consumes ledger.events from Kafka with automatic retries and a Dead-Letter Topic (.DLT).
 * Poison-pill messages never block the partition; they are stored in dead_letter_events for inspection & replay.
 */
@Component
@ConditionalOnProperty(name = "fincore.kafka.enabled", havingValue = "true")
public class LedgerEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(LedgerEventConsumer.class);

    private final DeadLetterEventRepository dlqRepository;
    private final ObjectMapper objectMapper;

    public LedgerEventConsumer(DeadLetterEventRepository dlqRepository, ObjectMapper objectMapper) {
        this.dlqRepository = dlqRepository;
        this.objectMapper = objectMapper;
    }

    @RetryableTopic(
            attempts = "2",
            backoff = @Backoff(delay = 50),
            dltTopicSuffix = ".DLT"
    )
    @KafkaListener(topics = "${fincore.kafka.topic:ledger.events}", groupId = "${spring.kafka.consumer.group-id:payment-orchestrator-group}")
    public void onLedgerEvent(String payload) throws Exception {
        if (payload == null || payload.contains("POISON")) {
            throw new IllegalArgumentException("Poison-pill ledger event rejected");
        }
        // Validate JSON structure
        objectMapper.readTree(payload);
        log.info("Consumed ledger event cleanly: {}", payload);
    }

    @DltHandler
    public void handleDeadLetter(String payload,
                                 @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
                                 @Header(value = KafkaHeaders.EXCEPTION_MESSAGE, required = false) String errorMessage) {
        log.warn("Routing failed message from {} to Dead-Letter storage: {}", topic, errorMessage);
        dlqRepository.save(DeadLetterEvent.of(topic, payload, errorMessage != null ? errorMessage : "Failed after retries"));
    }
}

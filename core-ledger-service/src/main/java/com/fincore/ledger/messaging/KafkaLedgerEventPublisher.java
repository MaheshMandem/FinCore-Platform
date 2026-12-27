package com.fincore.ledger.messaging;

import com.fincore.ledger.domain.OutboxEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "fincore.kafka.enabled", havingValue = "true")
public class KafkaLedgerEventPublisher implements LedgerEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;

    public KafkaLedgerEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                     @Value("${fincore.kafka.topic:ledger.events}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @Override
    public void publish(OutboxEvent event) {
        try {
            // Block briefly for broker ack so outbox row is only marked PUBLISHED after Kafka confirms write
            kafkaTemplate.send(topic, event.getAggregateId(), event.getPayload()).get(5, TimeUnit.SECONDS);
        } catch (Exception ex) {
            throw new IllegalStateException("Kafka publish failed for outbox event " + event.getId(), ex);
        }
    }
}

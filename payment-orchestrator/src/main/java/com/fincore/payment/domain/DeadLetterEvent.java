package com.fincore.payment.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dead_letter_events")
public class DeadLetterEvent {

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 100)
    private String topic;

    @Lob
    @Column(nullable = false)
    private String payload;

    @Column(name = "error_reason", length = 255)
    private String errorReason;

    @Column(nullable = false)
    private boolean replayed;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DeadLetterEvent() {
    }

    public static DeadLetterEvent of(String topic, String payload, String errorReason) {
        DeadLetterEvent event = new DeadLetterEvent();
        event.id = UUID.randomUUID().toString();
        event.topic = topic;
        event.payload = payload;
        event.errorReason = errorReason != null && errorReason.length() > 250
                ? errorReason.substring(0, 250) : errorReason;
        event.replayed = false;
        event.createdAt = Instant.now();
        return event;
    }

    public void markReplayed() {
        this.replayed = true;
    }

    public String getId() { return id; }
    public String getTopic() { return topic; }
    public String getPayload() { return payload; }
    public String getErrorReason() { return errorReason; }
    public boolean isReplayed() { return replayed; }
    public Instant getCreatedAt() { return createdAt; }
}

package com.fincore.ledger.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Append-only regulatory audit trail.
 * WHY IN A BANK: Every KYC decision, loan disbursement, and compliance action records
 * who did it, what changed, and the X-Trace-Id for forensic inspection.
 */
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "actor_id", nullable = false, length = 100)
    private String actorId;

    @Column(name = "actor_role", nullable = false, length = 40)
    private String actorRole;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(name = "resource_type", nullable = false, length = 40)
    private String resourceType;

    @Column(name = "resource_id", nullable = false, length = 36)
    private String resourceId;

    @Column(length = 500)
    private String details;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLog() {
    }

    public static AuditLog of(String actorId, String actorRole, String action,
                              String resourceType, String resourceId, String details, String traceId) {
        AuditLog log = new AuditLog();
        log.id = UUID.randomUUID().toString();
        log.actorId = actorId;
        log.actorRole = actorRole;
        log.action = action;
        log.resourceType = resourceType;
        log.resourceId = resourceId;
        log.details = details != null && details.length() > 495 ? details.substring(0, 495) : details;
        log.traceId = traceId;
        log.createdAt = Instant.now();
        return log;
    }

    public String getId() { return id; }
    public String getActorId() { return actorId; }
    public String getActorRole() { return actorRole; }
    public String getAction() { return action; }
    public String getResourceType() { return resourceType; }
    public String getResourceId() { return resourceId; }
    public String getDetails() { return details; }
    public String getTraceId() { return traceId; }
    public Instant getCreatedAt() { return createdAt; }
}

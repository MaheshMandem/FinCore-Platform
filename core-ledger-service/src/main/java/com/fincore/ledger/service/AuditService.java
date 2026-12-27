package com.fincore.ledger.service;

import com.fincore.ledger.domain.AuditLog;
import com.fincore.ledger.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(String actorId, String actorRole, String action,
                       String resourceType, String resourceId, String details, String traceId) {
        String safeActor = (actorId == null || actorId.isBlank()) ? "system" : actorId;
        String safeRole = (actorRole == null || actorRole.isBlank()) ? "SYSTEM" : actorRole;
        String safeTrace = (traceId == null || traceId.isBlank()) ? UUID.randomUUID().toString() : traceId;
        auditLogRepository.save(AuditLog.of(safeActor, safeRole, action, resourceType, resourceId, details, safeTrace));
    }

    @Transactional(readOnly = true)
    public List<AuditLog> recentLogs() {
        return auditLogRepository.findTop100ByOrderByCreatedAtDesc();
    }
}

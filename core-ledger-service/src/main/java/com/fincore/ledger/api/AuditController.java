package com.fincore.ledger.api;

import com.fincore.ledger.api.dto.KycLoanDtos.AuditLogResponse;
import com.fincore.ledger.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Regulatory Audit Trail", description = "Inspect immutable compliance & transaction audit logs")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/logs")
    @Operation(summary = "Get recent immutable audit logs")
    public List<AuditLogResponse> recentLogs() {
        return auditService.recentLogs().stream()
                .map(AuditLogResponse::from)
                .toList();
    }
}

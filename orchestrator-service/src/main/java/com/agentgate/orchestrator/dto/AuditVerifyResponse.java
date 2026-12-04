package com.agentgate.orchestrator.dto;

import java.util.UUID;

public record AuditVerifyResponse(
        String tenantId,
        int count,
        boolean valid,
        UUID brokenAt
) {
}
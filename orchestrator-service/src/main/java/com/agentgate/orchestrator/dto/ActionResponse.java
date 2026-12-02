package com.agentgate.orchestrator.dto;

import java.time.Instant;
import java.util.UUID;

public record ActionResponse(
        UUID id,
        String tenantId,
        String agentId,
        String tool,
        String status,
        Long actualCost,
        String failureReason,
        Instant createdAt
) {
}